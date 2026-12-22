# -*- coding: utf-8 -*-
"""
Gera o pacote de rotas e busca de um estado para o Lob Navegação, a partir de um arquivo .osm.pbf
(OpenStreetMap, ex.: https://download.geofabrik.de/south-america/brazil/sudeste-latest.osm.pbf).

Saídas:
  <nome>.rotas  grafo das ruas para calcular rotas (binário, lido direto do disco pelo app)
  <nome>.busca  banco SQLite com cidades, bairros, ruas, endereços e lugares para pesquisar

Uso:
  python -E -P gerar-rotas.py dados.osm.pbf saida/sp --bbox=-53.2,-25.4,-44.1,-19.7
(precisa de: pip install osmium numpy shapely scipy)
"""
import math
import os
import sqlite3
import struct
import sys
import time
import unicodedata

import numpy as np
import osmium

# ---------------------------------------------------------------- regras de trânsito
# classe, velocidade padrão (km/h)
VIAS = {
    "motorway": (0, 100), "trunk": (1, 80), "primary": (2, 60), "secondary": (3, 50),
    "tertiary": (4, 40), "unclassified": (5, 30), "residential": (6, 30),
    "motorway_link": (7, 60), "trunk_link": (7, 50), "primary_link": (7, 40),
    "secondary_link": (7, 35), "tertiary_link": (7, 30),
    "living_street": (8, 15), "service": (9, 15), "road": (5, 25),
}
SERVICO_FORA = {"parking_aisle", "driveway", "drive-through", "emergency_access"}
PROIBIDO = {"no", "private", "agricultural", "forestry", "delivery", "destination_no"}

LUGAR_TIPO = {"city": 0, "town": 0, "village": 0, "suburb": 1, "neighbourhood": 1, "quarter": 1, "hamlet": 1}
POI_CHAVES = {
    "amenity": {"fuel", "hospital", "clinic", "school", "university", "college", "police", "pharmacy",
                "bank", "restaurant", "fast_food", "parking", "bus_station", "townhall", "courthouse",
                "place_of_worship", "marketplace", "car_wash", "car_rental", "cinema", "theatre"},
    "shop": {"supermarket", "mall", "car", "car_repair", "car_parts", "tyres", "department_store", "hardware"},
    "tourism": {"hotel", "motel", "attraction", "museum", "viewpoint", "zoo", "theme_park", "camp_site"},
    "leisure": {"park", "stadium", "sports_centre"},
    "aeroway": {"aerodrome", "terminal"},
    "railway": {"station"},
    "public_transport": {"station"},
    "office": {"government"},
}


def normalizar(s):
    s = unicodedata.normalize("NFD", s.lower())
    s = "".join(c for c in s if unicodedata.category(c) != "Mn")
    return "".join(c if c.isalnum() else " " for c in s).split()


def limite(tags):
    """Limite oficial da via (km/h) se estiver no OpenStreetMap, senão 0."""
    ms = tags.get("maxspeed", "")
    try:
        v = float(ms.split()[0].replace(",", "."))
        if "mph" in ms:
            v *= 1.609
        v = int(round(v))
        return v if 5 <= v <= 150 else 0
    except (ValueError, IndexError):
        return 0


def velocidade(tags, padrao):
    ms = tags.get("maxspeed")
    if ms:
        try:
            v = float(ms.split()[0].replace(",", "."))
            if "mph" in ms:
                v *= 1.609
            if 5 <= v <= 140:
                # Quase nunca se anda no limite: usa 85% dele, sem passar muito do padrão da via em ruas
                return max(10, min(v * 0.85, max(padrao, v * 0.85)))
        except ValueError:
            pass
    return padrao


def mao(tags, classe):
    """(vai, volta) permitidos no sentido do desenho da via."""
    ow = tags.get("oneway", "")
    jn = tags.get("junction", "")
    if ow in ("yes", "1", "true"):
        return True, False
    if ow == "-1" or ow == "reverse":
        return False, True
    if ow == "no":
        return True, True
    if jn in ("roundabout", "circular") or classe == 0 or tags.get("highway") == "motorway_link":
        return True, False
    return True, True


def dist(lat1, lon1, lat2, lon2):
    r = 6371000.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(min(1.0, math.sqrt(a)))


# ---------------------------------------------------------------- leitura do OSM
class Leitor:
    def __init__(self, bbox):
        self.x0, self.y0, self.x1, self.y1 = bbox
        self.vias = []        # (ids np.int64, lats, lons, classe, kmh, vai, volta, nome, rotatoria)
        self.lugares = []     # (nome, tipo, lat, lon, peso, detalhe)
        self.enderecos = []   # (rua, numero, lat, lon)
        self.pois = []        # (nome, categoria, lat, lon)
        self.vias_id = []     # id da via no OSM, na mesma ordem de self.vias
        self.proibicoes = []  # (via de origem, nó, via de destino, obrigatória?) — conversões proibidas/obrigatórias
        self.proib_via = 0    # restrições que passam por uma via inteira (não suportadas)

    def dentro(self, lat, lon):
        return self.x0 <= lon <= self.x1 and self.y0 <= lat <= self.y1

    def objeto(self, tags, lat, lon):
        nome = tags.get("name")
        pl = tags.get("place")
        if nome and pl in LUGAR_TIPO:
            peso = {"city": 5, "town": 4, "village": 3, "suburb": 2}.get(pl, 1)
            try:
                peso += min(3, int(math.log10(max(1, int(tags.get("population", "0").replace(".", ""))))) // 2)
            except ValueError:
                pass
            self.lugares.append((nome, LUGAR_TIPO[pl], lat, lon, peso, pl))
            return
        num = tags.get("addr:housenumber")
        rua = tags.get("addr:street")
        if num and rua:
            self.enderecos.append((rua, num, lat, lon))
        if nome:
            for k, vals in POI_CHAVES.items():
                v = tags.get(k)
                if v and (v in vals):
                    self.pois.append((nome, v, lat, lon))
                    break

    def node(self, n):
        if not n.location.valid():
            return
        lat, lon = n.location.lat, n.location.lon
        if self.dentro(lat, lon):
            self.objeto(n.tags, lat, lon)

    def relation(self, r):
        """Conversão proibida (no_...) ou obrigatória (only_...) para carros, o dia todo."""
        tags = r.tags
        tipo = tags.get("restriction:motorcar") or tags.get("restriction:motor_vehicle") or tags.get("restriction")
        if not tipo or not tipo.startswith(("no_", "only_")):
            return
        if any(x in ("motorcar", "motor_vehicle") for x in tags.get("except", "").replace(" ", "").split(";")):
            return
        # restrição só em certos dias/horários (chaves antigas): não dá para saber a hora aqui, então ignora
        if any(k in tags for k in ("day_on", "hour_on", "day_off", "hour_off")):
            return
        de, para, no, via = [], [], [], False
        for m in r.members:
            if m.role == "from" and m.type == "w":
                de.append(m.ref)
            elif m.role == "to" and m.type == "w":
                para.append(m.ref)
            elif m.role == "via":
                if m.type == "n":
                    no.append(m.ref)
                else:
                    via = True
        if via:
            self.proib_via += 1
            return
        if len(no) != 1 or not de or not para:
            return
        so = tipo.startswith("only_")
        if so and len(para) != 1:
            return
        for a in de:
            for b in para:
                self.proibicoes.append((a, no[0], b, so))

    def way(self, w):
        tags = w.tags
        hw = tags.get("highway")
        nodes = w.nodes
        if len(nodes) < 2:
            return
        try:
            lats = np.fromiter((nd.location.lat for nd in nodes), dtype=np.float64, count=len(nodes))
            lons = np.fromiter((nd.location.lon for nd in nodes), dtype=np.float64, count=len(nodes))
        except osmium.InvalidLocationError:
            return
        if not np.any((lons >= self.x0) & (lons <= self.x1) & (lats >= self.y0) & (lats <= self.y1)):
            return
        if hw in VIAS:
            ids = np.fromiter((nd.ref for nd in nodes), dtype=np.int64, count=len(nodes))
            self.rua(w.id, tags, ids, lats, lons)
        elif not hw:
            # prédios / áreas com endereço ou nome: usa o centro aproximado
            self.objeto(tags, float(lats.mean()), float(lons.mean()))

    def rua(self, wid, tags, ids, lats, lons):
        hw = tags.get("highway")
        if tags.get("area") == "yes" or tags.get("service") in SERVICO_FORA:
            return
        acc = tags.get("motor_vehicle") or tags.get("motorcar") or tags.get("vehicle") or tags.get("access")
        if acc in PROIBIDO:
            return
        classe, padrao = VIAS[hw]
        vai, volta = mao(tags, classe)
        nome = tags.get("name") or tags.get("ref") or ""
        if tags.get("name") and tags.get("ref") and classe <= 2:
            nome = "%s (%s)" % (tags["name"], tags["ref"])
        rot = tags.get("junction") in ("roundabout", "circular")
        self.vias_id.append(wid)
        self.vias.append((ids, lats, lons, classe, velocidade(tags, padrao), vai, volta, nome, rot, limite(tags)))


def ler(pbf, bbox):
    l = Leitor(bbox)
    filtro = osmium.filter.KeyFilter("highway", "place", "addr:housenumber", "name",
                                     "restriction", "restriction:motorcar", "restriction:motor_vehicle")
    t = time.time()
    n = 0
    for obj in osmium.FileProcessor(pbf).with_locations().with_filter(filtro):
        if obj.is_node():
            l.node(obj)
        elif obj.is_way():
            l.way(obj)
        elif obj.is_relation():
            l.relation(obj)
        n += 1
        if n % 2_000_000 == 0:
            print("  lidos %d objetos, %d vias (%.0fs)" % (n, len(l.vias), time.time() - t), flush=True)
    print("vias %d, lugares %d, endereços %d, pontos %d" % (len(l.vias), len(l.lugares), len(l.enderecos), len(l.pois)))
    return l


# ---------------------------------------------------------------- grafo
CEL = 0.01  # tamanho da célula da grade espacial (graus)


def montar_proibicoes(l, ar, prim, no_id, fica, novo_id, novo):
    """Transforma as restrições do OSM em pares (aresta de chegada, aresta de saída) proibidos."""
    via_idx = {w: i for i, w in enumerate(l.vias_id)}
    por_no = {}
    for de, no, para, so in l.proibicoes:
        i = no_id.get(no)
        if i is None or not fica[i] or de not in via_idx:
            continue
        if para not in via_idx:
            continue
        por_no.setdefault(int(novo[novo_id[i]]), []).append((via_idx[de], via_idx[para], so))
    # arestas que chegam em cada nó com restrição
    chegam = {}
    alvo = np.isin(ar[:, 1], np.fromiter(por_no.keys(), dtype=np.int64, count=len(por_no)))
    for a in np.nonzero(alvo)[0].tolist():
        chegam.setdefault(int(ar[a, 1]), []).append(a)
    pares = set()
    for no, regras in por_no.items():
        saem = range(int(prim[no]), int(prim[no + 1]))
        for de, para, so in regras:
            ent = [a for a in chegam.get(no, ()) if ar[a, 10] == de]
            sai = [a for a in saem if ar[a, 10] == para]
            if len(ent) != 1:
                continue  # a via passa direto pelo cruzamento: não dá para saber de que lado vale
            # a mesma via nos dois papéis é proibição de retorno
            if de == para:
                sai = [a for a in sai if ar[a, 4] == ar[ent[0], 4]]
            if len(sai) != 1:
                continue
            if so:
                pares.update((ent[0], a) for a in saem if a != sai[0])
            else:
                pares.add((ent[0], sai[0]))
    print("conversões: %d restrições lidas, %d proibições gravadas, %d por via (ignoradas)" %
          (len(l.proibicoes), len(pares), l.proib_via))
    return np.array(sorted(pares), dtype=np.int64).reshape(-1, 2)


def montar_grafo(l, saida, bbox):
    t = time.time()
    todos = np.concatenate([v[0] for v in l.vias])
    unicos, contagem = np.unique(todos, return_counts=True)
    cruz = set(unicos[contagem >= 2].tolist())
    del todos, unicos, contagem

    # nós do grafo: cruzamentos e pontas de via
    no_id = {}
    no_lat = []
    no_lon = []

    def no(osm_id, lat, lon):
        i = no_id.get(osm_id)
        if i is None:
            i = len(no_lat)
            no_id[osm_id] = i
            no_lat.append(lat)
            no_lon.append(lon)
        return i

    nomes = {"": -1}
    lista_nomes = []

    def nome_idx(s):
        i = nomes.get(s)
        if i is None:
            i = len(lista_nomes)
            nomes[s] = i
            lista_nomes.append(s)
        return i

    pts = []          # geometria (lat, lon) de todos os trechos, em sequência
    arestas = []      # (de, para, comprimento dm, nome, geomOff, geomLen, reverso, classe, rotatória, kmh)
    for iv, (ids, lats, lons, classe, kmh, vai, volta, nome, rot, lim) in enumerate(l.vias):
        ni = nome_idx(nome)
        ini = 0
        n = len(ids)
        for k in range(1, n):
            if k == n - 1 or int(ids[k]) in cruz:
                a = no(int(ids[ini]), lats[ini], lons[ini])
                b = no(int(ids[k]), lats[k], lons[k])
                if a != b:
                    comp = 0.0
                    for j in range(ini, k):
                        comp += dist(lats[j], lons[j], lats[j + 1], lons[j + 1])
                    off = len(pts)
                    pts.extend(zip(lats[ini:k + 1].tolist(), lons[ini:k + 1].tolist()))
                    glen = k - ini + 1
                    dm = max(1, int(round(comp * 10)))
                    if vai:
                        arestas.append((a, b, dm, ni, off, glen, 0, classe, rot, kmh, lim, iv))
                    if volta:
                        arestas.append((b, a, dm, ni, off, glen, 1, classe, rot, kmh, lim, iv))
                ini = k
    print("grafo: %d nós, %d arestas, %d pontos (%.0fs)" % (len(no_lat), len(arestas), len(pts), time.time() - t))

    # Fica só com a maior rede de ruas em que dá para ir e voltar de qualquer ponto
    # (tira estacionamentos e condomínios isolados, que deixariam a rota sem caminho)
    from scipy.sparse import coo_matrix
    from scipy.sparse.csgraph import connected_components
    N0 = len(no_lat)
    src = np.fromiter((x[0] for x in arestas), dtype=np.int64, count=len(arestas))
    dst = np.fromiter((x[1] for x in arestas), dtype=np.int64, count=len(arestas))
    mat = coo_matrix((np.ones(len(src), dtype=np.int8), (src, dst)), shape=(N0, N0)).tocsr()
    _, rot = connected_components(mat, directed=True, connection="strong")
    principal = np.bincount(rot).argmax()
    fica = rot == principal
    novo_id = np.cumsum(fica) - 1
    arestas = [(int(novo_id[a]), int(novo_id[b]), *x[2:]) for x, a, b in zip(arestas, src.tolist(), dst.tolist())
               if fica[a] and fica[b]]
    no_lat = [v for v, f in zip(no_lat, fica.tolist()) if f]
    no_lon = [v for v, f in zip(no_lon, fica.tolist()) if f]
    print("rede principal: %d nós, %d arestas" % (len(no_lat), len(arestas)))

    # ordena os nós pela célula da grade (busca por proximidade rápida e acesso ao disco agrupado)
    x0, y0, x1, y1 = bbox
    cols = int(math.ceil((x1 - x0) / CEL))
    rows = int(math.ceil((y1 - y0) / CEL))
    lat_a = np.array(no_lat)
    lon_a = np.array(no_lon)
    cx = np.clip(((lon_a - x0) / CEL).astype(np.int64), 0, cols - 1)
    cy = np.clip(((lat_a - y0) / CEL).astype(np.int64), 0, rows - 1)
    cel = cy * cols + cx
    ordem = np.argsort(cel, kind="stable")
    novo = np.empty_like(ordem)
    novo[ordem] = np.arange(len(ordem))
    cel_ord = cel[ordem]
    cel_ini = np.searchsorted(cel_ord, np.arange(cols * rows + 1)).astype(np.int32)

    N = len(no_lat)
    E = len(arestas)
    # nome: 24 bits do índice (0xFFFFFF = sem nome) + 8 bits do limite oficial em km/h (0 = desconhecido)
    ar = np.array([(int(novo[a]), int(novo[b]), dm, (ni & 0xFFFFFF) | (lim << 24), off, glen, rv, cl, 1 if rt else 0, int(round(v)), iv)
                   for (a, b, dm, ni, off, glen, rv, cl, rt, v, lim, iv) in arestas], dtype=np.int64)
    del arestas
    ar = ar[np.argsort(ar[:, 0], kind="stable")]
    prim = np.searchsorted(ar[:, 0], np.arange(N + 1)).astype(np.int32)
    proib = montar_proibicoes(l, ar, prim, no_id, fica, novo_id, novo)
    meta = (ar[:, 5] & 0xFFFF) | (ar[:, 6] << 16) | (ar[:, 7] << 17) | (ar[:, 8] << 21) | (np.clip(ar[:, 9], 1, 255) << 24)

    pts_a = np.array(pts, dtype=np.float64)
    del pts
    blob = bytearray()
    off_nomes = [0]
    for s in lista_nomes:
        blob += s.encode("utf-8")
        off_nomes.append(len(blob))
    while len(blob) % 4:
        blob += b"\0"

    with open(saida + ".rotas.tmp", "wb") as f:
        f.write(b"LOBROTA1")
        f.write(struct.pack("<13i", 2, N, E, len(pts_a), len(lista_nomes), len(blob),
                            int(round(x0 * 1e6)), int(round(y0 * 1e6)), int(round(CEL * 1e6)), cols, rows,
                            int(round(x1 * 1e6)), int(round(y1 * 1e6))))
        f.write(struct.pack("<3i", len(proib), 0, 0))  # conversões proibidas; reservado (cabeçalho com 72 bytes)
        f.write(np.round(lat_a[ordem] * 1e6).astype("<i4").tobytes())
        f.write(np.round(lon_a[ordem] * 1e6).astype("<i4").tobytes())
        f.write(prim.astype("<i4").tobytes())
        f.write(cel_ini.astype("<i4").tobytes())
        # arestas: para, comprimento(dm), nome, geomOff, meta
        bloco = np.stack([ar[:, 1], ar[:, 2], ar[:, 3], ar[:, 4], meta], axis=1).astype("<i8")
        f.write(bloco.astype("<i4").tobytes())
        f.write(np.round(pts_a * 1e6).astype("<i4").tobytes())  # lat,lon intercalados
        f.write(np.array(off_nomes, dtype="<i4").tobytes())
        f.write(bytes(blob))
        # conversões proibidas: (aresta de chegada, aresta de saída), em ordem. Fica no fim para o app antigo ignorar.
        f.write(proib.astype("<i4").tobytes())
    os.replace(saida + ".rotas.tmp", saida + ".rotas")
    print("rotas: %.0f MB (%.0fs)" % (os.path.getsize(saida + ".rotas") / 1048576, time.time() - t))
    return lista_nomes


# ---------------------------------------------------------------- municípios
def ler_municipios(pbf, bbox):
    """Limites oficiais dos municípios (admin_level 8): para dizer em que cidade fica cada rua."""
    import shapely
    t = time.time()
    fab = osmium.geom.WKBFactory()
    nomes, geoms = [], []
    x0, y0, x1, y1 = bbox
    filtro = osmium.filter.TagFilter(("admin_level", "8"))
    for obj in osmium.FileProcessor(pbf, osmium.osm.RELATION | osmium.osm.WAY | osmium.osm.NODE).with_areas(filtro).with_filter(filtro):
        if not obj.is_area() or obj.tags.get("boundary") != "administrative" or "name" not in obj.tags:
            continue
        try:
            g = shapely.from_wkb(fab.create_multipolygon(obj))
        except Exception:
            continue
        b = g.bounds
        if b[2] < x0 or b[0] > x1 or b[3] < y0 or b[1] > y1:
            continue
        nomes.append(obj.tags["name"])
        geoms.append(g)
    print("municípios: %d (%.0fs)" % (len(nomes), time.time() - t), flush=True)
    return nomes, geoms


def cidade_de(pontos, nomes, geoms):
    """Para uma lista de (lat, lon), devolve o nome do município de cada um ('' se fora)."""
    import shapely
    if not geoms:
        return [""] * len(pontos)
    arvore = shapely.STRtree(geoms)
    pts = shapely.points([p[1] for p in pontos], [p[0] for p in pontos])
    idx_pt, idx_g = arvore.query(pts, predicate="within")
    saida = [""] * len(pontos)
    for i, gi in zip(idx_pt.tolist(), idx_g.tolist()):
        saida[i] = nomes[gi]
    return saida


# ---------------------------------------------------------------- busca
class Perto:
    """Acha o lugar (cidade / bairro) mais próximo de um ponto, com uma grade simples."""

    def __init__(self, itens, passo):
        self.passo = passo
        self.g = {}
        for it in itens:
            self.g.setdefault((int(it[2] // passo), int(it[3] // passo)), []).append(it)

    def achar(self, lat, lon, raio):
        cy, cx = int(lat // self.passo), int(lon // self.passo)
        melhor, md = None, raio
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                for it in self.g.get((cy + dy, cx + dx), ()):
                    d = dist(lat, lon, it[2], it[3])
                    if d < md:
                        md, melhor = d, it
        return melhor


def montar_busca(l, saida, municipios):
    t = time.time()
    cidades = Perto([x for x in l.lugares if x[1] == 0], 0.2)
    bairros = Perto([x for x in l.lugares if x[1] == 1], 0.05)
    pendentes = []  # (nome, bairro, tipo, lat, lon, peso) — a cidade é preenchida no fim, de uma vez

    def add(nome, tp, lat, lon, peso, com_bairro=True):
        b = bairros.achar(lat, lon, 2500) if com_bairro else None
        pendentes.append((nome, b[0] if b else "", tp, lat, lon, peso))

    linhas = []  # (nome, detalhe, tipo, lat, lon, peso)
    for nome, tp, lat, lon, peso, pl in l.lugares:
        if tp == 0:
            linhas.append((nome, "Cidade", 0, lat, lon, 50 + peso))
        else:
            add(nome, 1, lat, lon, 30 + peso, com_bairro=False)

    # ruas: junta trechos de mesmo nome que estão na mesma região (~3 km)
    ruas = {}
    for ids, lats, lons, classe, kmh, vai, volta, nome, rot, lim in l.vias:
        if not nome or classe == 9:
            continue
        m = len(lats) // 2
        lat, lon = float(lats[m]), float(lons[m])
        k = (nome, int(lat // 0.03), int(lon // 0.03))
        atual = ruas.get(k)
        if atual is None or len(lats) > atual[2]:
            ruas[k] = (lat, lon, len(lats), classe)
    for (nome, _, _), (lat, lon, _, classe) in ruas.items():
        add(nome, 2, lat, lon, 20 - classe)

    vistos = set()
    for rua, num, lat, lon in l.enderecos:
        k = (rua, num)
        if k in vistos:
            continue
        vistos.add(k)
        add("%s, %s" % (rua, num), 3, lat, lon, 25)

    for nome, cat, lat, lon in l.pois:
        add(nome, 4, lat, lon, 22)

    # cidade de cada item: pelo limite oficial do município; se não houver, a cidade mais próxima
    nomes_m, geoms_m = municipios
    cid = cidade_de([(p[3], p[4]) for p in pendentes], nomes_m, geoms_m)
    for (nome, bairro, tp, lat, lon, peso), c in zip(pendentes, cid):
        if not c:
            perto = cidades.achar(lat, lon, 25000)
            c = perto[0] if perto else ""
        if tp == 1:
            detalhe = "Bairro" + (", " + c if c else "")
        else:
            detalhe = ", ".join(x for x in (bairro if bairro != nome else "", c) if x)
        linhas.append((nome, detalhe, tp, lat, lon, peso))

    arq = saida + ".busca"
    if os.path.exists(arq + ".tmp"):
        os.remove(arq + ".tmp")
    db = sqlite3.connect(arq + ".tmp")
    db.executescript("""
        PRAGMA page_size=4096;
        CREATE TABLE lugares(id INTEGER PRIMARY KEY, nome TEXT, detalhe TEXT, tipo INT, lat REAL, lon REAL, peso INT);
        CREATE VIRTUAL TABLE busca USING fts4(texto, prefix="2,3");
        CREATE TABLE info(chave TEXT PRIMARY KEY, valor TEXT);
    """)
    db.executemany("INSERT INTO lugares VALUES(?,?,?,?,?,?,?)",
                   ((i + 1, n, d, tp, round(la, 6), round(lo, 6), p) for i, (n, d, tp, la, lo, p) in enumerate(linhas)))
    db.executemany("INSERT INTO busca(docid, texto) VALUES(?,?)",
                   ((i + 1, " ".join(normalizar(n + " " + d))) for i, (n, d, tp, la, lo, p) in enumerate(linhas)))
    db.execute("INSERT INTO info VALUES('versao','1')")
    db.commit()
    db.execute("INSERT INTO busca(busca) VALUES('optimize')")
    db.commit()
    db.execute("VACUUM")
    db.close()
    os.replace(arq + ".tmp", arq)
    print("busca: %d itens, %.0f MB (%.0fs)" % (len(linhas), os.path.getsize(arq) / 1048576, time.time() - t))


def ler_ruas(pbf, areas):
    """Lê só ruas e conversões, uma vez, para vários estados: areas = {uf: bbox}. Devolve {uf: Leitor}."""
    t = time.time()
    leitores = {uf: Leitor(b) for uf, b in areas.items()}
    filtro = osmium.filter.KeyFilter("highway", "restriction", "restriction:motorcar", "restriction:motor_vehicle")
    lista = list(leitores.values())
    for obj in osmium.FileProcessor(pbf).with_locations().with_filter(filtro):
        if obj.is_way():
            if obj.tags.get("highway") not in VIAS or len(obj.nodes) < 2:
                continue
            try:
                cs = [(nd.ref, nd.location.lat, nd.location.lon) for nd in obj.nodes]
            except osmium.InvalidLocationError:
                continue
            ids, lats, lons = zip(*cs)
            ids = np.array(ids, dtype=np.int64)
            lats = np.array(lats, dtype=np.float64)
            lons = np.array(lons, dtype=np.float64)
            for l in lista:
                if np.any((lons >= l.x0) & (lons <= l.x1) & (lats >= l.y0) & (lats <= l.y1)):
                    l.rua(obj.id, obj.tags, ids, lats, lons)
        elif obj.is_relation():
            lista[0].relation(obj)
    for l in lista[1:]:
        l.proibicoes, l.proib_via = lista[0].proibicoes, lista[0].proib_via
    print("ruas lidas (%.0fs): %s" % (time.time() - t, ", ".join("%s %d" % (u, len(l.vias)) for u, l in leitores.items())), flush=True)
    return leitores


def main():
    if len(sys.argv) >= 4 and sys.argv[1] == "--regiao":
        # python gerar-rotas.py --regiao <pbf> <pasta> sp=x0,y0,x1,y1 rj=...   (só rotas, lê o arquivo uma vez)
        areas = {a.split("=")[0]: [float(x) for x in a.split("=")[1].split(",")] for a in sys.argv[4:]}
        leitores = ler_ruas(sys.argv[2], areas)
        for uf in list(leitores):
            print("== " + uf, flush=True)
            montar_grafo(leitores.pop(uf), os.path.join(sys.argv[3], uf), areas[uf])
        return
    if len(sys.argv) < 4:
        print(__doc__)
        sys.exit(1)
    pbf, saida = sys.argv[1], sys.argv[2]
    bbox = [float(x) for x in next(a for a in sys.argv if a.startswith("--bbox=")).split("=", 1)[1].split(",")]
    os.makedirs(os.path.dirname(saida) or ".", exist_ok=True)
    so_rotas = "--so-rotas" in sys.argv  # pula a busca (quando só o formato das rotas mudou)
    municipios = None if so_rotas else ler_municipios(pbf, bbox)
    l = ler(pbf, bbox)
    if not so_rotas:
        montar_busca(l, saida, municipios)
    montar_grafo(l, saida, bbox)


if __name__ == "__main__":
    main()
