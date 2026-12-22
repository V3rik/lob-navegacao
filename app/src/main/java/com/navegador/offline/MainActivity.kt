package com.navegador.offline

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RectF
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.OpenableColumns
import android.view.Choreographer
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.EditText
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.Gravity
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.geojson.LineString
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    companion object {
        /** Link padrão da lista de mapas (pode ser trocado pelo usuário no app). */
        const val LINK_PADRAO = "https://github.com/V3rik/navegador-offline-mapas/releases/latest/download/mapas.json"
        // Fila de trabalho em segundo plano, compartilhada (não morre quando a tela fecha)
        private val bg = Executors.newSingleThreadExecutor()
        // Sincronização numa fila própria: pode demorar sem atrasar o resto do app
        private val bgSync = Executors.newSingleThreadExecutor()
    }

    // ---------- peças do app ----------
    private lateinit var prefs: SharedPreferences
    private lateinit var db: AlertDb
    private lateinit var som: Som
    private lateinit var motor: MotorAlertas
    private lateinit var limiteVel: LimiteVelocidade
    private lateinit var osm: OsmSync
    private lateinit var sim: Simulador
    private val h = Handler(Looper.getMainLooper())

    // ---------- mapa ----------
    private lateinit var mapView: MapView
    private var map: MapLibreMap? = null
    private var estilo: Style? = null
    private var arquivoMapa: String? = null

    // ---------- estado ----------
    private var temPosicao = false
    private var lat = -15.79; private var lon = -47.88
    private var rumo = 0.0; private var kmh = 0.0
    private var precisao = 0f
    private var ultimaLoc: Location? = null
    private var seguir = true
    private var modo3d = true
    private var noite = false
    private var sincronizando = false
    private var avisouExcesso = false
    private var latAlertasMapa = 0.0; private var lonAlertasMapa = 0.0
    private var ultimoSalvo = 0L

    // animação suave do carro e da câmera
    private var aLat0 = 0.0; private var aLon0 = 0.0; private var aRumo0 = 0.0
    private var aLat1 = 0.0; private var aLon1 = 0.0; private var aRumo1 = 0.0
    private var aIni = 0L; private var aDur = 1000L
    private var cLat = 0.0; private var cLon = 0.0; private var cRumo = 0.0
    private var cZoom = 16.5
    private var ultimoQuadro = 0L
    private var iniciado = false
    private var radaresSalvos = 0

    // ---------- tela ----------
    private lateinit var streetCard: LinearLayout
    private lateinit var streetIconBox: FrameLayout
    private lateinit var streetName: TextView
    private lateinit var streetSub: TextView
    private lateinit var statusPill: LinearLayout
    private lateinit var clock: TextView
    private lateinit var gpsStatus: TextView
    private lateinit var netStatus: TextView
    private lateinit var alertCard: LinearLayout
    private lateinit var alertIconBox: FrameLayout
    private lateinit var alertIcon: ImageView
    private lateinit var alertTitle: TextView
    private lateinit var alertDist: TextView
    private lateinit var alertBarBg: FrameLayout
    private lateinit var alertBar: View
    private lateinit var speedView: SpeedView
    private lateinit var limitBadge: TextView
    private lateinit var sideButtons: LinearLayout
    private lateinit var btnCenter: ImageButton
    private lateinit var btn3d: TextView
    private lateinit var btnNight: ImageButton
    private lateinit var btnSound: ImageButton
    private lateinit var btnMark: ImageButton
    private lateinit var btnMenu: ImageButton
    private lateinit var caption: TextView
    private lateinit var attribution: TextView
    private lateinit var toast: TextView
    private lateinit var markPanel: LinearLayout
    private lateinit var menuPanel: View
    private lateinit var menuInfo: TextView
    private lateinit var setupPanel: LinearLayout
    private lateinit var setupText: TextView
    private lateinit var setupProgress: TextView
    private lateinit var streetIcon: ImageView
    private lateinit var btnSearch: ImageButton
    private lateinit var searchPanel: LinearLayout
    private lateinit var searchField: EditText
    private lateinit var searchMsg: TextView
    private lateinit var searchResults: LinearLayout
    private lateinit var routePanel: LinearLayout
    private lateinit var routeTitle: TextView
    private lateinit var routeInfo: TextView
    private lateinit var routeGo: TextView

    // ---------- rota ----------
    private var rota: RotaPronta? = null
    private var guia: Guia? = null
    private var navegando = false
    private var calculando = false
    private var destino: Lugar? = null
    private var ultimoRecalculo = 0L
    private var buscaPendente: Runnable? = null
    private val filaBusca = java.util.concurrent.Executors.newSingleThreadExecutor()  // só para a busca
    @Volatile private var geracaoBusca = 0
    private var fracDesenhada = -1.0      // quanto da rota já foi apagado na linha azul
    private var setaDesenhada = -2        // índice da instrução com seta desenhada

    // ---------- limite pela rua do pacote de rotas ----------
    private var limGrafo: Int? = null
    private var limEstimado = false
    private var ultLim = 0L
    private var calcLim = false

    // ---------- carro por cima do mapa e câmera ----------
    private lateinit var carOverlay: ImageView
    private var ultLargTela = 0
    private var carroNoMapa = true         // true = desenhado pelo mapa (modo livre); false = imagem fixa (seguindo)
    private var ultCamLat = 0.0; private var ultCamLon = 0.0; private var ultCamRumo = -1.0
    private var ultCamZoom = 0.0; private var ultCam3d = false; private var ultCamAlt = 0

    // ---------- segundo plano ----------
    private var visivel = false
    private var pausado = false        // GPS e avisos desligados enquanto o app está escondido
    private var pararAoSair = false    // tocou em "Parar avisos" com o app aberto
    private var ultMovimento = 0L
    private var wake: android.os.PowerManager.WakeLock? = null

    // ---------- rodízio ----------
    private lateinit var rodizioCard: LinearLayout
    private lateinit var rodizioTitle: TextView
    private lateinit var rodizioSub: TextView
    private var rodizioFalado = ""

    // =====================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // O motor do mapa precisa de OpenGL ES 3.0. Sem ele, avisa em vez de fechar sozinho.
        val gl = (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).deviceConfigurationInfo.reqGlEsVersion
        if (gl < 0x30000) {
            setContentView(TextView(this).apply {
                text = "Esta multimídia tem OpenGL ES ${gl shr 16}.${gl and 0xffff}, e o mapa 3D precisa de OpenGL ES 3.0 ou mais novo.\n\n" +
                    "Anote esta mensagem e envie para quem fez o app: dá para criar uma versão compatível."
                textSize = 20f; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#0F1522")); setPadding(48, 48, 48, 48)
            })
            return
        }
        MapLibre.getInstance(this)
        iniciado = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)
        telaCheia()
        ligarViews()
        ajustarTela()

        prefs = getSharedPreferences("config", Context.MODE_PRIVATE)
        db = AlertDb(this)
        som = Som(this, prefs.getBoolean("vozCadu", true))
        som.vozLigada = prefs.getBoolean("voz", true)
        motor = MotorAlertas(db, som) { mostrarLegenda(it) }
        limiteVel = LimiteVelocidade(db)
        osm = OsmSync(db)
        sim = Simulador { onPosicao(it, true) }
        modo3d = prefs.getBoolean("3d", true)
        lat = prefs.getFloat("lat", -15.79f).toDouble()
        lon = prefs.getFloat("lon", -47.88f).toDouble()
        cLat = lat; cLon = lon
        cZoom = if (prefs.contains("lat")) 15.5 else 4.0
        noite = calcularNoite()

        mapView.onCreate(savedInstanceState)
        mapView.setMaximumFps(30)  // a multimídia não precisa de 60 quadros por segundo
        mapView.getMapAsync { m -> prepararMapa(m) }

        arquivoMapa = acharMapa()
        if (arquivoMapa == null && !prefs.getBoolean("semMapa", false)) mostrarSetup()
        carregarPacotes()

        pedirPermissoes()
        aplicarTema()
        atualizarBotoes()
        h.post(tique)
    }

    private fun ligarViews() {
        mapView = findViewById(R.id.mapView)
        streetCard = findViewById(R.id.streetCard); streetIconBox = findViewById(R.id.streetIconBox)
        streetName = findViewById(R.id.streetName); streetSub = findViewById(R.id.streetSub)
        statusPill = findViewById(R.id.statusPill); clock = findViewById(R.id.clock)
        gpsStatus = findViewById(R.id.gpsStatus); netStatus = findViewById(R.id.netStatus)
        alertCard = findViewById(R.id.alertCard); alertIconBox = findViewById(R.id.alertIconBox)
        alertIcon = findViewById(R.id.alertIcon); alertTitle = findViewById(R.id.alertTitle)
        alertDist = findViewById(R.id.alertDist); alertBarBg = findViewById(R.id.alertBarBg); alertBar = findViewById(R.id.alertBar)
        speedView = findViewById(R.id.speedView); limitBadge = findViewById(R.id.limitBadge)
        sideButtons = findViewById(R.id.sideButtons)
        btnCenter = findViewById(R.id.btnCenter); btn3d = findViewById(R.id.btn3d); btnNight = findViewById(R.id.btnNight)
        btnSound = findViewById(R.id.btnSound); btnMark = findViewById(R.id.btnMark); btnMenu = findViewById(R.id.btnMenu)
        caption = findViewById(R.id.caption); attribution = findViewById(R.id.attribution); toast = findViewById(R.id.toast)
        markPanel = findViewById(R.id.markPanel); menuPanel = findViewById(R.id.menuPanel); menuInfo = findViewById(R.id.menuInfo)
        setupPanel = findViewById(R.id.setupPanel); setupText = findViewById(R.id.setupText); setupProgress = findViewById(R.id.setupProgress)
        streetIcon = findViewById(R.id.streetIcon); btnSearch = findViewById(R.id.btnSearch)
        searchPanel = findViewById(R.id.searchPanel); searchField = findViewById(R.id.searchField)
        searchMsg = findViewById(R.id.searchMsg); searchResults = findViewById(R.id.searchResults)
        routePanel = findViewById(R.id.routePanel); routeTitle = findViewById(R.id.routeTitle)
        routeInfo = findViewById(R.id.routeInfo); routeGo = findViewById(R.id.routeGo)
        carOverlay = findViewById(R.id.carOverlay)
        carOverlay.setImageBitmap(Desenhos.carro(this))
        rodizioCard = findViewById(R.id.rodizioCard); rodizioTitle = findViewById(R.id.rodizioTitle); rodizioSub = findViewById(R.id.rodizioSub)
        rodizioCard.background = Desenhos.redondo(Color.parseColor("#D7263D"), 16 * resources.displayMetrics.density)
        rodizioCard.setOnClickListener { pedirPlaca() }
        findViewById<View>(R.id.menuPlaca).setOnClickListener { menuPanel.visibility = View.GONE; pedirPlaca() }
        findViewById<View>(R.id.menuFundo).setOnClickListener {
            val novo = !segundoPlano()
            prefs.edit().putBoolean("segundoPlano", novo).apply()
            if (novo) ligarServico() else ServicoAvisos.encerrar()
            atualizarMenu()
            avisar(if (novo) "Os avisos continuam com outro app na tela" else "Os avisos param quando você sair do app")
        }
        findViewById<View>(R.id.menuVoz).setOnClickListener {
            val novo = som.cadu == null
            prefs.edit().putBoolean("vozCadu", novo).apply()
            som.trocarVoz(novo)
            atualizarMenu()
            avisar(if (novo) "Voz Cadu: carregando, leva alguns segundos" else "Voz do Android")
        }

        btnSearch.setOnClickListener {
            if (navegando || routePanel.visibility == View.VISIBLE) encerrarRota(true) else abrirBusca()
        }
        findViewById<View>(R.id.searchClose).setOnClickListener { fecharBusca() }
        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { agendarBusca(350) }
        })
        searchField.setOnEditorActionListener { _, acao, _ ->
            if (acao == EditorInfo.IME_ACTION_SEARCH) { agendarBusca(0); esconderTeclado(); true } else false
        }
        routeGo.setOnClickListener { iniciarNavegacao() }
        findViewById<View>(R.id.routeSave).setOnClickListener { destino?.let { salvarLugar(it) } }
        findViewById<View>(R.id.routeCancel).setOnClickListener { encerrarRota(false) }

        val d = resources.displayMetrics.density
        streetCard.background = Desenhos.gradienteAzul(this)
        streetIconBox.background = Desenhos.redondo(Color.argb(40, 255, 255, 255), 14 * d)
        limitBadge.background = Desenhos.placaLimite(this)

        btnCenter.setOnClickListener { seguir = true; atualizarBotoes() }
        btn3d.setOnClickListener {
            modo3d = !modo3d; prefs.edit().putBoolean("3d", modo3d).apply(); atualizarBotoes()
        }
        btnNight.setOnClickListener {
            // toque: alterna dia/noite manual; segurar: volta para automático (pelo horário)
            val novo = if (noite) 1 else 2
            prefs.edit().putInt("modoNoite", novo).apply()
            trocarNoite(novo == 2)
            avisar(if (novo == 2) "Modo noturno" else "Modo diurno")
        }
        btnNight.setOnLongClickListener {
            prefs.edit().putInt("modoNoite", 0).apply()
            trocarNoite(calcularNoite()); avisar("Dia/noite automático pelo horário"); true
        }
        btnSound.setOnClickListener {
            som.vozLigada = !som.vozLigada; prefs.edit().putBoolean("voz", som.vozLigada).apply()
            atualizarBotoes(); avisar(if (som.vozLigada) "Voz e beep ativados" else "Voz e beep desativados")
        }
        btnMark.setOnClickListener { menuPanel.visibility = View.GONE; alternar(markPanel) }
        btnMenu.setOnClickListener { markPanel.visibility = View.GONE; atualizarMenu(); menuPanel.bringToFront(); alternar(menuPanel) }

        findViewById<View>(R.id.markRadar).setOnClickListener { marcar(Tipo.RADAR) }
        findViewById<View>(R.id.markBump).setOnClickListener { marcar(Tipo.LOMBADA) }
        findViewById<View>(R.id.markPolice).setOnClickListener { marcar(Tipo.POLICIA) }

        findViewById<View>(R.id.menuSync).setOnClickListener { menuPanel.visibility = View.GONE; sincronizar(true) }
        findViewById<View>(R.id.menuSim).setOnClickListener { menuPanel.visibility = View.GONE; alternarSimulacao() }
        findViewById<View>(R.id.menuMap).setOnClickListener { menuPanel.visibility = View.GONE; escolherArquivo() }
        findViewById<View>(R.id.menuClose).setOnClickListener { menuPanel.visibility = View.GONE }

        findViewById<View>(R.id.setupPick).setOnClickListener { escolherArquivo() }
        findViewById<View>(R.id.setupLink).setOnClickListener { mostrarLista(prefs.getString("linkMapa", LINK_PADRAO)!!) }
        findViewById<View>(R.id.menuLink).setOnClickListener { menuPanel.visibility = View.GONE; mostrarLista(prefs.getString("linkMapa", LINK_PADRAO)!!) }
        // segurar o botão abre a opção de usar outro link (para quem hospedar os próprios mapas)
        findViewById<View>(R.id.setupLink).setOnLongClickListener { pedirLink(); true }
        findViewById<View>(R.id.menuLink).setOnLongClickListener { menuPanel.visibility = View.GONE; pedirLink(); true }
        findViewById<View>(R.id.setupSkip).setOnClickListener {
            prefs.edit().putBoolean("semMapa", true).apply(); setupPanel.visibility = View.GONE
        }
    }

    private fun alternar(v: View) { v.visibility = if (v.visibility == View.VISIBLE) View.GONE else View.VISIBLE }

    @Suppress("DEPRECATION")
    private fun telaCheia() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && iniciado) telaCheia()
    }

    // =====================================================================
    // Mapa
    private fun prepararMapa(m: MapLibreMap) {
        map = m
        m.uiSettings.isLogoEnabled = false
        m.uiSettings.isAttributionEnabled = false
        m.uiSettings.isCompassEnabled = false
        m.setMaxZoomPreference(19.0)
        m.addOnCameraMoveStartedListener { motivo ->
            if (motivo == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && seguir) {
                seguir = false; atualizarBotoes()
            }
        }
        m.addOnMapLongClickListener { p ->
            if (sim.ativo && !navegando) { sim.irPara(p.latitude, p.longitude); avisar("Simulação indo para o ponto escolhido") }
            else if (!navegando) prepararRota(Lugar("Ponto escolhido no mapa", "", 5, p.latitude, p.longitude, 0))
            true
        }
        m.moveCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(LatLng(lat, lon)).zoom(cZoom).build()))
        carregarEstilo()
        if (visivel) ligarQuadros()
    }

    private fun ligarQuadros() {
        Choreographer.getInstance().removeFrameCallback(quadro)
        Choreographer.getInstance().postFrameCallback(quadro)
    }

    private fun carregarEstilo() {
        val m = map ?: return
        val json = EstiloMapa.gerar(arquivoMapa, noite)
        m.setStyle(Style.Builder().fromJson(json)) { st ->
            estilo = st
            st.addImage("carro", Desenhos.carro(this))
            st.addImage("seta", Desenhos.pontaSeta(this))
            fracDesenhada = -1.0; setaDesenhada = -2; carroNoMapa = true
            st.addImage(Tipo.RADAR, Desenhos.marcador(this, Color.parseColor("#E24B4A"), R.drawable.ic_radar))
            st.addImage(Tipo.LOMBADA, Desenhos.marcador(this, Color.parseColor("#EF9F27"), R.drawable.ic_bump))
            st.addImage(Tipo.POLICIA, Desenhos.marcador(this, Color.parseColor("#2F6FE0"), R.drawable.ic_police))
            latAlertasMapa = 0.0
            atualizarAlertasNoMapa()
            desenharCarro()
            desenharRota()
        }
    }

    private fun ult3dCam() = ultCam3d

    /** Seguindo o carro, ele fica sempre no mesmo lugar da tela: uma imagem fixa por cima do mapa,
     *  em vez de mandar a posição para o mapa a cada quadro. */
    private fun posicionarCarroFixo(m: MapLibreMap) {
        val st = estilo
        if (carroNoMapa) {
            st?.getSourceAs<GeoJsonSource>("carro")?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            carroNoMapa = false
        }
        val p = m.projection.toScreenLocation(LatLng(cLat, cLon))
        carOverlay.x = p.x - carOverlay.width / 2f
        carOverlay.y = p.y - carOverlay.height / 2f
        carOverlay.scaleY = if (modo3d) 0.62f else 1f
        carOverlay.visibility = View.VISIBLE
        ultLargTela = mapView.width
    }

    private fun desenharCarro() {
        val st = estilo ?: return
        if (!temPosicao || !carroNoMapa) return
        val f = Feature.fromGeometry(Point.fromLngLat(cLon, cLat))
        f.addNumberProperty("r", cRumo)
        st.getSourceAs<GeoJsonSource>("carro")?.setGeoJson(f)
    }

    private fun atualizarAlertasNoMapa() {
        val st = estilo ?: return
        val la = if (temPosicao) lat else cLat
        val lo = if (temPosicao) lon else cLon
        if (latAlertasMapa != 0.0 && Geo.dist(la, lo, latAlertasMapa, lonAlertasMapa) < 400) return
        latAlertasMapa = la; lonAlertasMapa = lo
        bg.execute {
            val lista = db.perto(la, lo, 8000.0)
            val feats = lista.map { a ->
                Feature.fromGeometry(Point.fromLngLat(a.lon, a.lat)).also { it.addStringProperty("t", a.tipo) }
            }
            val radares = db.contagem()[Tipo.RADAR] ?: 0
            h.post {
                if (isDestroyed || estilo !== st) return@post
                radaresSalvos = radares
                st.getSourceAs<GeoJsonSource>("alertas")?.setGeoJson(FeatureCollection.fromFeatures(feats))
            }
        }
    }

    /** Quadro a quadro: anda com o carro suavemente entre as leituras do GPS e move a câmera. */
    private val quadro = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            Choreographer.getInstance().postFrameCallback(this)
            val agora = System.currentTimeMillis()
            if (agora - ultimoQuadro < 30) return  // ~30 quadros por segundo bastam e poupam a multimídia
            ultimoQuadro = agora
            val m = map ?: return
            if (!temPosicao) return
            val f = ((agora - aIni).toDouble() / aDur).coerceIn(0.0, 1.0)
            cLat = aLat0 + (aLat1 - aLat0) * f
            cLon = aLon0 + (aLon1 - aLon0) * f
            val dr = ((aRumo1 - aRumo0) % 360 + 540) % 360 - 180
            cRumo = (aRumo0 + dr * f + 360) % 360
            if (seguir) {
                // câmera mais perto do carro; abre um pouco com a velocidade
                val zAlvo = 18.1 - (kmh / 110.0).coerceIn(0.0, 1.0) * 1.7
                cZoom += (zAlvo - cZoom) * 0.05
                val alt = mapView.height
                val mudou = Math.abs(cLat - ultCamLat) > 1e-7 || Math.abs(cLon - ultCamLon) > 1e-7 ||
                    Math.abs(cRumo - ultCamRumo) > 0.05 || Math.abs(cZoom - ultCamZoom) > 0.002 ||
                    modo3d != ult3dCam() || alt != ultCamAlt
                if (mudou) {   // parado: nada muda, o mapa não redesenha (poupa a multimídia)
                    val pos = CameraPosition.Builder()
                        .target(LatLng(cLat, cLon))
                        .zoom(cZoom)
                        .tilt(if (modo3d) 58.0 else 0.0)
                        .bearing(cRumo)
                        .padding(0.0, alt * (if (modo3d) 0.42 else 0.25), 0.0, 0.0)
                        .build()
                    m.moveCamera(CameraUpdateFactory.newCameraPosition(pos))
                    if (modo3d != ultCam3d || alt != ultCamAlt || mapView.width != ultLargTela || carroNoMapa) posicionarCarroFixo(m)
                    ultCamLat = cLat; ultCamLon = cLon; ultCamRumo = cRumo; ultCamZoom = cZoom
                    ultCam3d = modo3d; ultCamAlt = alt
                }
            } else {
                if (!carroNoMapa) { carOverlay.visibility = View.GONE; carroNoMapa = true; ultCamRumo = -1.0 }
                if (Math.abs(cLat - ultCamLat) > 1e-7 || Math.abs(cLon - ultCamLon) > 1e-7 || Math.abs(cRumo - ultCamRumo) > 0.2) {
                    desenharCarro(); ultCamLat = cLat; ultCamLon = cLon; ultCamRumo = cRumo
                }
            }
        }
    }

    // =====================================================================
    // GPS e posição
    private fun pedirPermissoes() {
        if (Build.VERSION.SDK_INT < 23) { iniciarGps(); return }
        val lista = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            lista += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT <= 29 && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            lista += Manifest.permission.READ_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            lista += Manifest.permission.POST_NOTIFICATIONS  // notificação dos avisos em segundo plano
        if (lista.isEmpty()) iniciarGps() else requestPermissions(lista.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        iniciarGps()
        if (arquivoMapa == null) {
            arquivoMapa = acharMapa()
            if (arquivoMapa != null) { setupPanel.visibility = View.GONE; carregarEstilo() }
        }
    }

    private val ouvinteGps = object : LocationListener {
        override fun onLocationChanged(location: Location) { onPosicao(location, false) }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) { gpsStatus.text = "GPS desligado" }
    }

    private fun iniciarGps() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            if (lm.allProviders.contains(LocationManager.GPS_PROVIDER))
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, ouvinteGps, Looper.getMainLooper())
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, ouvinteGps, Looper.getMainLooper())
            val ultima = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (ultima != null && !temPosicao) onPosicao(ultima, false)
            ligarServico()
        } catch (e: SecurityException) {
            gpsStatus.text = "Sem permissão de GPS"
        }
    }

    private fun onPosicao(loc: Location, simulado: Boolean) {
        if (sim.ativo && !simulado) return
        // Leituras de rede (pouco precisas) só servem enquanto o GPS não pegou
        if (!simulado && loc.provider == LocationManager.NETWORK_PROVIDER && temPosicao &&
            ultimaLoc?.provider == LocationManager.GPS_PROVIDER) return

        val ant = ultimaLoc
        val vel = when {
            loc.hasSpeed() -> loc.speed * 3.6
            ant != null && loc.time > ant.time ->
                Geo.dist(ant.latitude, ant.longitude, loc.latitude, loc.longitude) / ((loc.time - ant.time) / 1000.0) * 3.6
            else -> 0.0
        }
        kmh = if (vel < 2) 0.0 else vel
        val novoRumo = when {
            kmh > 4 && loc.hasBearing() -> loc.bearing.toDouble()
            ant != null && Geo.dist(ant.latitude, ant.longitude, loc.latitude, loc.longitude) > 8 ->
                Geo.bearing(ant.latitude, ant.longitude, loc.latitude, loc.longitude)
            else -> rumo
        }
        precisao = loc.accuracy
        val agora = System.currentTimeMillis()

        if (!temPosicao) {
            cLat = loc.latitude; cLon = loc.longitude; cRumo = novoRumo
            if (cZoom < 12) cZoom = 16.0
        }
        aLat0 = cLat; aLon0 = cLon; aRumo0 = cRumo
        aLat1 = loc.latitude; aLon1 = loc.longitude; aRumo1 = novoRumo
        aDur = if (ant == null) 1L else (loc.time - ant.time).coerceIn(300L, 1500L)
        aIni = agora
        lat = loc.latitude; lon = loc.longitude; rumo = novoRumo
        temPosicao = true
        ultimaLoc = loc

        limiteVel.posicao(lat, lon, rumo, kmh)
        atualizarLimiteDaRua(agora)
        motor.posicao(lat, lon, rumo, kmh, limiteVel.limite)
        guia?.let { g ->
            g.posicao(lat, lon, kmh, precisao)
            if (visivel) atualizarDesenhoDaRota(g)
            if (g.chegou) {
                h.postDelayed({ if (guia === g) encerrarRota(false) }, 4000)
            } else if (g.foraDaRota && !calculando && agora - ultimoRecalculo > 8000) {
                ultimoRecalculo = agora
                destino?.let { d -> som.falar("Recalculando", "rota"); mostrarLegenda("Recalculando a rota"); calcularRota(d, true) }
            }
        }
        if (kmh > 5) ultMovimento = agora
        atualizarPainel()
        if (visivel) atualizarAlertasNoMapa()
        if (!simulado) {
            gpsStatus.text = "GPS ±${precisao.toInt()} m"
            if (agora - ultimoSalvo > 30_000) {
                ultimoSalvo = agora
                prefs.edit().putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).apply()
            }
            sincronizar(false)
        } else gpsStatus.text = "Simulação"
    }

    /** Limite da rua pelo pacote de rotas (funciona offline). A cada 2 s ou 25 m, fora da tela principal. */
    private var limLat = 0.0; private var limLon = 0.0
    private fun atualizarLimiteDaRua(agora: Long) {
        if (calcLim || !Rotas.temAlgum()) return
        if (agora - ultLim < 2000 && Geo.dist(lat, lon, limLat, limLon) < 25) return
        ultLim = agora; limLat = lat; limLon = lon; calcLim = true
        val la = lat; val lo = lon; val ru = if (kmh > 4) rumo else -1.0
        bg.execute {
            val r = try { Rotas.limiteEm(la, lo, ru) } catch (_: Exception) { null }
            h.post {
                calcLim = false
                if (isDestroyed) return@post
                limGrafo = r?.first; limEstimado = r?.second ?: false
                atualizarPainel()
            }
        }
    }

    private fun atualizarPainel() {
        val av = motor.atual
        // ordem: limite do radar à frente > placa sincronizada pela internet > limite da rua no pacote offline
        val oficial = limiteVel.limite ?: (if (!limEstimado) limGrafo else null)
        val limite = av?.limite ?: oficial ?: limGrafo
        val acima = limite != null && kmh > limite + 2
        speedView.kmh = kmh.toInt()
        speedView.acima = acima
        limitBadge.text = limite?.toString() ?: "--"
        // estimado pelo tipo de via (sem placa cadastrada): placa um pouco apagada
        limitBadge.alpha = if (limite == null) 0.45f else if (av?.limite == null && oficial == null) 0.7f else 1f
        val lim = oficial
        if (lim != null && kmh > lim + 3 && !avisouExcesso) {
            avisouExcesso = true
            som.falar("Reduza a velocidade")
            mostrarLegenda("Reduza a velocidade")
        }
        if (lim == null || kmh < lim - 2) avisouExcesso = false
    }

    // =====================================================================
    // Laço da tela (10x por segundo): beep do radar, cartão de aviso, relógio, nome da rua
    private var contTique = 0
    private val tique = object : Runnable {
        override fun run() {
            contTique++
            motor.tique(kmh)
            atualizarCartaoAviso()
            if (contTique % 10 == 0) {
                clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                val on = online()
                netStatus.text = if (sincronizando) "● Sincronizando" else if (on) "● Online" else "● Offline"
                netStatus.setTextColor(Color.parseColor(if (on) "#2F80ED" else "#1D9E75"))
            }
            if (visivel && contTique % (if (navegando) 5 else 20) == 0) atualizarNomeRua()
            // escondido e parado há 30 minutos (carro estacionado): desliga para não gastar bateria
            if (!visivel && System.currentTimeMillis() - ultMovimento > 30 * 60_000L) { pausar(); return }
            if (contTique % 100 == 1) atualizarRodizio()
            rodizioCard.alpha = if (alertCard.alpha > 0.05f) 0f else 1f
            if (visivel && contTique % 600 == 0 && prefs.getInt("modoNoite", 0) == 0) {
                val n = calcularNoite(); if (n != noite) trocarNoite(n)
            }
            h.postDelayed(this, 100)
        }
    }

    private fun atualizarCartaoAviso() {
        val av = motor.atual
        if (av == null) {
            if (alertCard.alpha > 0f) alertCard.animate().alpha(0f).translationX(20f).setDuration(300).start()
            return
        }
        if (alertCard.alpha < 1f && alertCard.animate() != null) alertCard.animate().alpha(1f).translationX(0f).setDuration(300).start()
        val (cor, icone, titulo) = when (av.alerta.tipo) {
            Tipo.RADAR -> Triple("#E24B4A", R.drawable.ic_radar, if (av.limite != null) "Radar ${av.limite} km/h" else "Radar")
            Tipo.POLICIA -> Triple("#2F6FE0", R.drawable.ic_police, "Posto policial")
            else -> Triple("#EF9F27", R.drawable.ic_bump, "Lombada")
        }
        val c = Color.parseColor(cor)
        val d = resources.displayMetrics.density
        alertIconBox.background = Desenhos.redondo(c, 22 * d)
        alertIcon.setImageResource(icone)
        alertIcon.setColorFilter(Color.WHITE)
        alertTitle.text = titulo
        val acima = av.limite != null && kmh > av.limite + 2
        alertDist.text = "em ${Geo.fmt(av.distancia)}" + if (acima) " · reduza" else ""
        alertBar.background = Desenhos.redondo(c, 3 * d)
        val frac = (av.distancia / (av.alcance + 100)).coerceIn(0.0, 1.0)
        val lp = alertBar.layoutParams
        lp.width = (alertBarBg.width * frac).toInt().coerceAtLeast(1)
        alertBar.layoutParams = lp
    }

    private fun atualizarNomeRua() {
        val g = guia
        if (navegando && g != null) { mostrarProximaManobra(g); return }
        val m = map ?: return
        if (!temPosicao) return
        var nome: String? = null
        try {
            val p = m.projection.toScreenLocation(LatLng(cLat, cLon))
            val r = 14 * resources.displayMetrics.density
            val area = RectF(p.x - r, p.y - r, p.x + r, p.y + r)
            for (camada in listOf("rua-rodovia", "rua-principal", "rua-local", "rua-servico")) {
                nome = m.queryRenderedFeatures(area, camada).firstOrNull { f ->
                    f.hasProperty("name") && !(f.hasProperty("is_tunnel") && f.getBooleanProperty("is_tunnel") == true) &&
                        !f.getStringProperty("name").startsWith("Passagem Subterr")
                }?.getStringProperty("name")
                if (nome != null) break
            }
        } catch (_: Exception) {}
        if (nome == null) nome = limiteVel.nomeVia
        streetIcon.rotation = 0f
        streetName.text = nome ?: if (arquivoMapa == null) "Sem arquivo de mapa" else "Siga em frente"
        streetSub.text = if (sim.ativo) "Simulação · segure o dedo no mapa para virar"
            else "Modo livre · $radaresSalvos radares salvos"
    }

    // =====================================================================
    // Marcar alerta, sincronizar, simulação
    private fun marcar(tipo: String) {
        markPanel.visibility = View.GONE
        if (!temPosicao) { avisar("Ainda sem posição do GPS"); return }
        db.marcar(tipo, lat, lon, if (tipo == Tipo.RADAR && kmh > 5) rumo else null)
        motor.recarregar()
        latAlertasMapa = 0.0
        atualizarAlertasNoMapa()
        val nome = when (tipo) { Tipo.RADAR -> "Radar"; Tipo.POLICIA -> "Posto policial"; else -> "Lombada" }
        avisar("$nome marcado aqui. Fica salvo no aparelho")
    }

    private fun online(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        return cm.activeNetworkInfo?.isConnected == true
    }

    private fun sincronizar(manual: Boolean) {
        if (sincronizando) return
        if (!temPosicao) { if (manual) avisar("Ainda sem posição do GPS"); return }
        if (!online()) { if (manual) avisar("Sem internet agora. Os dados salvos continuam valendo"); return }
        if (!manual && !osm.precisaAlertas(lat, lon) && !osm.precisaVias(lat, lon)) return
        sincronizando = true
        val la = lat; val lo = lon
        if (manual) avisar("Baixando radares e limites da região…")
        bgSync.execute {
            val msg = try {
                val r = osm.sincronizar(la, lo, manual)
                "Sincronizado: ${r.alertas} alertas e ${r.vias} ruas com limite"
            } catch (e: Exception) {
                "Não deu para sincronizar agora (${e.message ?: "erro de rede"})"
            }
            h.post {
                if (isDestroyed) return@post
                sincronizando = false
                motor.recarregar(); limiteVel.recarregar()
                latAlertasMapa = 0.0; atualizarAlertasNoMapa()
                if (manual) avisar(msg)
            }
        }
    }

    private fun alternarSimulacao() {
        if (sim.ativo) {
            sim.parar(); avisar("Simulação encerrada")
            temPosicao = false; ultimaLoc = null
            iniciarGps()
        } else {
            val la = if (temPosicao) lat else map?.cameraPosition?.target?.latitude ?: lat
            val lo = if (temPosicao) lon else map?.cameraPosition?.target?.longitude ?: lon
            ultimaLoc = null
            seguir = true; atualizarBotoes()
            sim.iniciar(la, lo, rumo)
            val r = rota
            if (navegando && r != null) { sim.seguirRota(r.lats, r.lons, r.acum); avisar("Simulação seguindo a rota") }
            else avisar("Simulação: segure o dedo no mapa para escolher o caminho")
        }
    }

    private fun atualizarMenu() {
        val c = db.contagem()
        val ultima = db.meta("sync_ultima")?.toLongOrNull()
        val quando = if (ultima == null) "nunca" else {
            val min = (System.currentTimeMillis() - ultima) / 60000
            if (min < 60) "há $min min" else if (min < 1440) "há ${min / 60} h" else "há ${min / 1440} dias"
        }
        val mapa = arquivoMapa?.let { val f = File(it); "${f.name} (${f.length() / 1_048_576} MB)" } ?: "nenhum"
        menuInfo.text = "Radares: ${c[Tipo.RADAR] ?: 0} · Lombadas: ${c[Tipo.LOMBADA] ?: 0} · Postos: ${c[Tipo.POLICIA] ?: 0}\n" +
            "Ruas com limite: ${c["vias"] ?: 0}\nÚltima sincronização: $quando\nMapa: $mapa"
        findViewById<TextView>(R.id.menuFundo).text = "Avisos em segundo plano: " + if (segundoPlano()) "ligado" else "desligado"
        findViewById<TextView>(R.id.menuVoz).text = "Voz: " + when (som.cadu?.estado) {
            VozCadu.Estado.PRONTA -> "Cadu"
            VozCadu.Estado.CARREGANDO -> "Cadu (carregando…)"
            VozCadu.Estado.LENTA -> "Android (Cadu é lenta aqui)"
            VozCadu.Estado.INDISPONIVEL -> "Android (Cadu não abriu)"
            null -> "Android"
        }
        findViewById<TextView>(R.id.menuSim).text = if (sim.ativo) "Encerrar simulação" else "Iniciar simulação de viagem"
    }

    // =====================================================================
    // Arquivo do mapa (.pmtiles)
    private fun acharMapa(): String? {
        prefs.getString("mapa", null)?.let { if (File(it).canRead()) return it }
        val pastas = ArrayList<File>()
        getExternalFilesDir(null)?.let { pastas += it; pastas += File(it, "mapas") }
        if (Build.VERSION.SDK_INT <= 29 && (Build.VERSION.SDK_INT < 23 ||
                checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)) {
            @Suppress("DEPRECATION")
            val ext = Environment.getExternalStorageDirectory()
            pastas += ext; pastas += File(ext, "Download"); pastas += File(ext, "Mapas")
            File("/storage").listFiles()?.forEach { pastas += it; pastas += File(it, "Download"); pastas += File(it, "Mapas") }
            File("/mnt/media_rw").listFiles()?.forEach { pastas += it }
        }
        for (p in pastas) {
            val achado = p.listFiles()?.filter { it.isFile && it.name.endsWith(".pmtiles", true) && it.canRead() && !it.name.contains(' ') }
                ?.maxByOrNull { it.length() }
            if (achado != null) {
                prefs.edit().putString("mapa", achado.absolutePath).apply()
                return achado.absolutePath
            }
        }
        return null
    }

    private fun mostrarSetup() {
        setupText.text = "Para ver as ruas e os prédios, o app precisa do mapa do Brasil ou do seu estado.\n\n" +
            "Toque em \"Baixar mapa do estado\" (precisa de internet, de preferência Wi-Fi) ou escolha um arquivo .pmtiles " +
            "do pendrive. Depois de baixado, o mapa funciona sem internet.\n\n" +
            "Os avisos de radar, lombada e polícia funcionam mesmo sem o mapa."
        setupProgress.visibility = View.GONE
        setupPanel.visibility = View.VISIBLE
    }

    // ---------- mapa por link ----------
    private fun pedirLink() {
        val campo = android.widget.EditText(this).apply {
            setText(prefs.getString("linkMapa", LINK_PADRAO))
            hint = "https://…/mapas.json ou …/sp.pmtiles"
            setSingleLine(true)
            selectAll()
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Baixar mapa do estado")
            .setMessage("Cole o link do mapa (arquivo .pmtiles) ou da lista de mapas (.json).")
            .setView(campo)
            .setPositiveButton("Baixar") { _, _ ->
                val url = campo.text.toString().trim()
                if (!url.startsWith("http")) { avisar("Link inválido"); return@setPositiveButton }
                prefs.edit().putString("linkMapa", url).apply()
                if (BaixarMapa.ehLista(url)) mostrarLista(url) else baixarDoLink(url, BaixarMapa.nomeDoLink(url), 0)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun mostrarLista(url: String) {
        if (!online()) { avisar("Sem internet agora"); return }
        avisar("Buscando a lista de mapas…")
        Thread {
            val lista = try { BaixarMapa.lerLista(url) } catch (e: Exception) { null }
            h.post {
                if (isDestroyed) return@post
                if (lista.isNullOrEmpty()) { avisar("Não consegui ler a lista de mapas desse link"); return@post }
                val itens = ordenarPorPerto(lista)
                val meu = itens.firstOrNull()?.takeIf { temPosicaoOuSalva() && it.contem(posLat(), posLon()) }
                val nomes = itens.map { i ->
                    val nome = i.nome.replace(" (mapa + rotas)", "")
                    val aqui = if (i === meu) "📍 $nome (seu estado)" else nome
                    if (i.mb > 0) "$aqui  ·  ${tamanhoTexto(i.mb)}" else aqui
                }.toTypedArray()
                android.app.AlertDialog.Builder(this)
                    .setTitle("Escolha o estado")
                    .setItems(nomes) { _, i -> baixarDoLink(itens[i].url, itens[i].arquivo, itens[i].mb, itens[i]) }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }.start()
    }

    private fun temPosicaoOuSalva() = temPosicao || prefs.contains("lat")
    private fun posLat() = if (temPosicao) lat else prefs.getFloat("lat", 0f).toDouble()
    private fun posLon() = if (temPosicao) lon else prefs.getFloat("lon", 0f).toDouble()

    /** O estado onde a pessoa está vai para o topo (o menor retângulo que contém a posição). */
    private fun ordenarPorPerto(lista: List<BaixarMapa.Item>): List<BaixarMapa.Item> {
        if (!temPosicaoOuSalva()) return lista
        val la = posLat(); val lo = posLon()
        val meu = lista.filter { it.url.isNotEmpty() && it.contem(la, lo) }.minByOrNull { it.area() } ?: return lista
        val soRotas = lista.firstOrNull { it.url.isEmpty() && it.extras.map { e -> e.arquivo } == meu.extras.map { e -> e.arquivo } }
        return listOfNotNull(meu, soRotas) + lista.filter { it !== meu && it !== soRotas }
    }

    // =====================================================================
    // Rodízio de São Paulo
    private fun pedirPlaca() {
        val campo = android.widget.EditText(this).apply {
            setText(prefs.getString("placa", ""))
            hint = "ABC1D23"
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.AllCaps(), android.text.InputFilter.LengthFilter(8))
            selectAll()
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Placa do carro")
            .setMessage("Usada só para avisar o rodízio de São Paulo (fica guardada apenas neste aparelho).")
            .setView(campo)
            .setPositiveButton("Salvar") { _, _ ->
                val p = campo.text.toString().trim().uppercase()
                if (!Rodizio.placaValida(p)) { avisar("Placa inválida. Exemplo: ABC1D23 ou ABC-1234"); return@setPositiveButton }
                prefs.edit().putString("placa", p).apply()
                val f = Rodizio.finalDaPlaca(p)!!
                avisar("Placa final $f: rodízio na ${Rodizio.nomeDoDia(f)}")
                rodizioFalado = ""
                atualizarRodizio()
            }
            .setNeutralButton("Remover") { _, _ -> prefs.edit().remove("placa").apply(); atualizarRodizio() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun atualizarRodizio() {
        val placa = prefs.getString("placa", null)
        val la = if (temPosicao) lat else posLat(); val lo = if (temPosicao) lon else posLon()
        val perto = temPosicaoOuSalva() && Rodizio.naRegiao(la, lo)
        if (placa == null) {
            rodizioCard.visibility = View.GONE
            // na primeira vez que o app é usado perto de São Paulo, pergunta a placa
            if (perto && temPosicao && !prefs.getBoolean("placaPerguntada", false) && setupPanel.visibility != View.VISIBLE) {
                prefs.edit().putBoolean("placaPerguntada", true).apply()
                pedirPlaca()
            }
            return
        }
        val f = Rodizio.finalDaPlaca(placa)
        if (f == null || !perto || !Rodizio.hojeE(f) || !Rodizio.aindaHoje()) { rodizioCard.visibility = View.GONE; return }
        val agoraRestrito = Rodizio.noHorario()
        val dentro = temPosicao && Rodizio.naArea(la, lo)
        if (agoraRestrito) {
            rodizioTitle.text = "⛔ Rodízio agora · final $f"
            rodizioSub.text = if (dentro) "Você está no centro expandido (7h–10h e 17h–20h)"
                else "Não entre no centro expandido até ${if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 12) "10h" else "20h"}"
        } else {
            rodizioTitle.text = "Hoje é seu rodízio · final $f"
            rodizioSub.text = "Centro expandido: 7h–10h e 17h–20h"
        }
        rodizioCard.visibility = View.VISIBLE
        val chave = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + (if (agoraRestrito) "r" else "d") + (if (dentro) "i" else "")
        if (chave != rodizioFalado) {
            val falar = !rodizioFalado.startsWith(chave.substring(0, 8)) || (agoraRestrito && dentro)
            rodizioFalado = chave
            if (falar) som.falar(if (agoraRestrito && dentro) "Você está na área do rodízio"
                else "Hoje é seu rodízio")
        }
    }

    private fun tamanhoTexto(mb: Int) = if (mb >= 1024) String.format("%.1f GB", mb / 1024.0).replace('.', ',') else "$mb MB"

    private fun baixarDoLink(url: String, arquivo: String, mbPrevisto: Int, item: BaixarMapa.Item? = null) {
        if (!online()) { avisar("Sem internet agora"); return }
        val pasta = File(getExternalFilesDir(null), "mapas").apply { mkdirs() }
        if (mbPrevisto > 0 && StatFs(pasta.absolutePath).availableBytes < (mbPrevisto + 100L) * 1_048_576) {
            avisar("Espaço insuficiente: precisa de ${tamanhoTexto(mbPrevisto + 100)} livres"); return
        }
        val destino = File(pasta, arquivo.ifEmpty { "mapa.pmtiles" })
        val soExtras = url.isEmpty()
        setupPanel.visibility = View.VISIBLE
        setupText.text = (if (soExtras) "Baixando rotas e busca" else "Baixando o mapa ($arquivo)") +
            ". Deixe o app aberto e conectado à internet.\n" +
            "Se a conexão cair, toque em \"Baixar mapa do estado\" de novo: o download continua de onde parou."
        setupProgress.visibility = View.VISIBLE
        setupProgress.text = "Iniciando…"
        Thread {
            try {
                val prog: (Long, Long) -> Unit = { feito, total ->
                    h.post {
                        setupProgress.text = if (total > 0) "${feito * 100 / total}% · ${feito / 1_048_576} de ${total / 1_048_576} MB"
                            else "${feito / 1_048_576} MB"
                    }
                }
                val jaTem = item != null && item.bytes > 0 && destino.length() == item.bytes
                if (!soExtras && !jaTem) {
                    if (item != null && item.partes.isNotEmpty()) BaixarMapa.baixarPartes(item.partes, item.tamanhos, destino, prog)
                    else BaixarMapa.baixar(url, destino, prog)
                }
                // pacote de rotas e busca do estado
                val extras = item?.extras ?: emptyList()
                for ((i, ex) in extras.withIndex()) {
                    val f = File(pasta, ex.arquivo)
                    if (ex.bytes > 0 && f.length() == ex.bytes) continue
                    h.post { setupText.text = "Baixando rotas e busca (${i + 1} de ${extras.size}). Deixe o app aberto e conectado." }
                    BaixarMapa.baixar(ex.url, f, prog)
                }
                h.post {
                    if (isDestroyed) return@post
                    if (!soExtras) {
                        prefs.edit().putString("mapa", destino.absolutePath).putBoolean("semMapa", false).apply()
                        arquivoMapa = destino.absolutePath
                        carregarEstilo()
                    }
                    setupPanel.visibility = View.GONE
                    carregarPacotes()
                    avisar(if (extras.isNotEmpty()) "Pronto! Mapa, rotas e busca funcionam sem internet" else "Mapa baixado! Agora funciona sem internet")
                }
            } catch (e: Exception) {
                h.post { setupProgress.text = "Parou: ${e.message}. Toque em \"Baixar mapa do estado\" para continuar." }
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun escolherArquivo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try { startActivityForResult(i, 42) } catch (e: Exception) { avisar("Esta multimídia não tem seletor de arquivos") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 42 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        copiarMapa(uri)
    }

    private fun copiarMapa(uri: Uri) {
        var tamanho = -1L
        var nome = "mapa.pmtiles"
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val iS = c.getColumnIndex(OpenableColumns.SIZE); if (iS >= 0 && !c.isNull(iS)) tamanho = c.getLong(iS)
                val iN = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (iN >= 0) nome = c.getString(iN) ?: nome
            }
        }
        if (!nome.endsWith(".pmtiles", true)) { avisar("Escolha um arquivo .pmtiles"); return }
        val pasta = File(getExternalFilesDir(null), "mapas").apply { mkdirs() }
        val livre = StatFs(pasta.absolutePath).availableBytes
        if (tamanho > 0 && tamanho > livre - 50_000_000) {
            avisar("Espaço insuficiente: precisa de ${tamanho / 1_048_576} MB livres"); return
        }
        val destino = File(pasta, nome.replace(' ', '_'))
        val tmp = File(pasta, destino.name + ".parcial")
        setupPanel.visibility = View.VISIBLE
        setupText.text = "Copiando o mapa para a memória do aparelho. Pode levar alguns minutos…"
        setupProgress.visibility = View.VISIBLE
        bg.execute {
            try {
                contentResolver.openInputStream(uri)!!.use { ent ->
                    tmp.outputStream().use { sai ->
                        val buf = ByteArray(1 shl 20)
                        var total = 0L; var ultimo = 0L
                        while (true) {
                            val n = ent.read(buf); if (n < 0) break
                            sai.write(buf, 0, n); total += n
                            if (total - ultimo > 20_000_000) {
                                ultimo = total
                                val t = total
                                h.post {
                                    setupProgress.text = if (tamanho > 0) "${t * 100 / tamanho}% · ${t / 1_048_576} de ${tamanho / 1_048_576} MB"
                                        else "${t / 1_048_576} MB"
                                }
                            }
                        }
                    }
                }
                destino.delete(); tmp.renameTo(destino)
                h.post {
                    if (isDestroyed) return@post
                    prefs.edit().putString("mapa", destino.absolutePath).apply()
                    arquivoMapa = destino.absolutePath
                    setupPanel.visibility = View.GONE
                    carregarEstilo()
                    avisar("Mapa carregado")
                }
            } catch (e: Exception) {
                tmp.delete()
                h.post { setupProgress.text = "Erro ao copiar: ${e.message}" }
            }
        }
    }

    // =====================================================================
    // Busca de endereço e rota (offline)
    private fun pastaMapas() = File(getExternalFilesDir(null), "mapas").apply { mkdirs() }

    private fun carregarPacotes() {
        val pasta = pastaMapas()
        bg.execute { try { Rotas.carregar(pasta); Busca.carregar(pasta) } catch (_: Exception) {} }
    }

    private fun abrirBusca() {
        menuPanel.visibility = View.GONE; markPanel.visibility = View.GONE
        searchPanel.visibility = View.VISIBLE
        searchMsg.text = "Carregando…"
        bg.execute {
            try { Rotas.carregar(pastaMapas()); Busca.carregar(pastaMapas()) } catch (_: Exception) {}
            val tem = Busca.temAlgum()
            h.post {
                if (isDestroyed) return@post
                searchMsg.text = if (tem) "Digite o endereço, um lugar, bairro ou cidade. Também dá para segurar o dedo no mapa."
                    else "Falta o pacote de rotas e busca do seu estado. Toque em ☰ › \"Baixar mapa do estado\" e escolha o estado: " +
                        "o pacote vem junto. Sem ele, dá para segurar o dedo no mapa, mas a rota também precisa do pacote."
                if (searchField.text.isNotEmpty()) agendarBusca(0) else mostrarSalvos()
            }
        }
        searchField.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun fecharBusca() {
        esconderTeclado()
        searchPanel.visibility = View.GONE
        telaCheia()
    }

    private fun esconderTeclado() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(searchField.windowToken, 0)
    }

    private fun agendarBusca(atraso: Long) {
        buscaPendente?.let { h.removeCallbacks(it) }
        val r = Runnable { buscar(searchField.text.toString()) }
        buscaPendente = r
        h.postDelayed(r, if (atraso > 0) 250 else 0)
    }

    private fun buscar(texto: String) {
        if (texto.trim().length < 2) { searchResults.removeAllViews(); searchMsg.text = ""; mostrarSalvos(); return }
        val la = if (temPosicao) lat else cLat
        val lo = if (temPosicao) lon else cLon
        searchMsg.text = "Buscando…"
        val minha = ++geracaoBusca
        filaBusca.execute {
            if (minha != geracaoBusca) return@execute  // já digitou outra coisa: pula
            val res = try { Busca.pesquisar(texto, la, lo) } catch (e: Exception) { emptyList() }
            h.post {
                if (isDestroyed || searchField.text.toString() != texto) return@post
                mostrarResultados(res)
            }
        }
    }

    // ---------- endereços salvos e recentes (ficam só no aparelho) ----------
    private fun lerLugares(chave: String): MutableList<Lugar> {
        val out = ArrayList<Lugar>()
        try {
            val arr = org.json.JSONArray(prefs.getString(chave, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += Lugar(o.getString("n"), o.optString("d"), o.optInt("t", 4), o.getDouble("la"), o.getDouble("lo"), 0)
            }
        } catch (_: Exception) {}
        return out
    }

    private fun gravarLugares(chave: String, lista: List<Lugar>) {
        val arr = org.json.JSONArray()
        for (l in lista) arr.put(org.json.JSONObject().put("n", l.nome).put("d", l.detalhe).put("t", l.tipo).put("la", l.lat).put("lo", l.lon))
        prefs.edit().putString(chave, arr.toString()).apply()
    }

    private fun salvarLugar(l: Lugar) {
        val campo = android.widget.EditText(this).apply {
            setText(l.nome); setSingleLine(true); selectAll()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Salvar endereço")
            .setMessage("Dê um nome (por exemplo Casa ou Trabalho). Ele aparece ao abrir a busca.")
            .setView(campo)
            .setPositiveButton("Salvar") { _, _ ->
                val nome = campo.text.toString().trim().ifEmpty { l.nome }
                val det = if (nome != l.nome) l.nome + (if (l.detalhe.isNotEmpty()) " · " + l.detalhe else "") else l.detalhe
                val lista = lerLugares("salvos")
                lista.removeAll { it.nome.equals(nome, true) || Geo.dist(it.lat, it.lon, l.lat, l.lon) < 15 }
                lista.add(0, Lugar(nome, det, 6, l.lat, l.lon, 0))
                gravarLugares("salvos", lista)
                avisar("★ $nome salvo")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun guardarRecente(l: Lugar) {
        if (l.tipo == 6) return
        val lista = lerLugares("recentes")
        lista.removeAll { Geo.dist(it.lat, it.lon, l.lat, l.lon) < 15 }
        lista.add(0, l)
        gravarLugares("recentes", lista.take(8))
    }

    /** Com a busca vazia: mostra os salvos e os últimos destinos. */
    private fun mostrarSalvos() {
        val la = if (temPosicao) lat else cLat; val lo = if (temPosicao) lon else cLon
        val salvos = lerLugares("salvos"); val recentes = lerLugares("recentes")
        for (l in salvos + recentes) l.distancia = Geo.dist(la, lo, l.lat, l.lon)
        searchResults.removeAllViews()
        if (salvos.isNotEmpty()) { titulo("Salvos (segure para apagar)"); desenharItens(salvos, "salvos") }
        if (recentes.isNotEmpty()) { titulo("Recentes"); desenharItens(recentes, "recentes") }
    }

    private fun titulo(t: String) {
        val d = resources.displayMetrics.density
        searchResults.addView(TextView(this).apply {
            text = t; textSize = 13f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#2F80ED")); setPadding((10 * d).toInt(), (12 * d).toInt(), 0, (2 * d).toInt())
        })
    }

    private fun mostrarResultados(lista: List<Lugar>) {
        searchResults.removeAllViews()
        if (lista.isEmpty() && Busca.temAlgum()) { searchMsg.text = "Nada encontrado. Tente só o nome da rua ou do lugar."; return }
        if (lista.isNotEmpty()) searchMsg.text = if (lista.first().aproximado) "Número não encontrado no mapa: vai para a rua." else ""
        desenharItens(lista, null)
    }

    private fun desenharItens(lista: List<Lugar>, chave: String?) {
        val d = resources.displayMetrics.density
        val txt = Color.parseColor(if (noite) "#EAF2FF" else "#13202F")
        val mudo = Color.parseColor(if (noite) "#93A6C4" else "#55637A")
        for (l in lista) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
                isClickable = true
                setOnClickListener { fecharBusca(); prepararRota(l) }
                if (chave != null) setOnLongClickListener {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setMessage("Apagar \"${l.nome}\"?")
                        .setPositiveButton("Apagar") { _, _ ->
                            gravarLugares(chave, lerLugares(chave).filterNot { it.nome == l.nome && Geo.dist(it.lat, it.lon, l.lat, l.lon) < 15 })
                            mostrarSalvos()
                        }
                        .setNegativeButton("Cancelar", null).show()
                    true
                }
            }
            item.addView(TextView(this).apply {
                text = (if (l.tipo == 6) "★ " else "") + l.nome; textSize = 17f; setTextColor(txt); maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            val partes = listOfNotNull(if (l.tipo == 6) null else l.tipoTexto(), l.detalhe.ifEmpty { null }, Geo.fmt(l.distancia))
            item.addView(TextView(this).apply {
                text = partes.joinToString("  ·  "); textSize = 13f; setTextColor(mudo); maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            searchResults.addView(item)
            searchResults.addView(View(this).apply {
                setBackgroundColor(Color.argb(30, 127, 127, 127))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
            })
        }
    }

    private fun prepararRota(l: Lugar) {
        if (!temPosicao) { avisar("Ainda sem posição do GPS"); return }
        destino = l
        routePanel.visibility = View.VISIBLE
        routeTitle.text = l.nome
        routeInfo.text = "Calculando a rota…"
        routeGo.visibility = View.GONE
        atualizarBotoes()
        calcularRota(l, false)
    }

    /** Calcula a rota da posição atual até [l] (em segundo plano). */
    private fun calcularRota(l: Lugar, recalculo: Boolean) {
        if (calculando) return
        calculando = true
        val la = lat; val lo = lon; val r = rumo; val v = kmh
        bg.execute {
            var erro: String? = null
            var pronta: RotaPronta? = null
            try {
                Rotas.carregar(pastaMapas())
                val gr = Rotas.grafoPara(la, lo, l.lat, l.lon)
                if (gr == null) erro = if (!Rotas.temAlgum()) "Falta o pacote de rotas do estado (☰ › Baixar mapa do estado)"
                    else "Esse destino fica fora do pacote de rotas baixado"
                else {
                    val o = gr.encaixar(la, lo, if (v > 8) r else -1.0)
                    val d = gr.encaixar(l.lat, l.lon, -1.0, 2000.0)
                    if (o == null) erro = "Não achei uma rua perto de você"
                    else if (d == null) erro = "Não achei uma rua perto do destino"
                    else {
                        val t0 = System.currentTimeMillis()
                        val c = gr.calcular(o, d)
                        android.util.Log.i("LobRota", "calculo ${System.currentTimeMillis() - t0} ms")
                        if (c == null) erro = "Não encontrei um caminho até lá"
                        else pronta = RotaPronta.montar(gr, c, l.nome, l.lat, l.lon)
                    }
                }
            } catch (e: Throwable) {
                erro = "Erro ao calcular a rota (${e.message ?: e.javaClass.simpleName})"
            }
            h.post {
                calculando = false
                if (isDestroyed || destino !== l) return@post
                if (pronta == null) {
                    if (recalculo) avisar(erro ?: "Não deu para recalcular") else routeInfo.text = erro
                    return@post
                }
                rota = pronta
                desenharRota()
                if (recalculo && navegando) {
                    guia = Guia(pronta, { som.preparar(it) }) { falarRota(it) }
                } else {
                    routeInfo.text = resumoRota(pronta, pronta.total)
                    routeGo.visibility = View.VISIBLE
                    mostrarRotaInteira(pronta)
                }
            }
        }
    }

    private fun resumoRota(r: RotaPronta, falta: Double): String {
        val seg = r.segundos * (falta / r.total.coerceAtLeast(1.0))
        val min = Math.round(seg / 60.0).toInt().coerceAtLeast(1)
        val tempo = if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
        val chegada = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + (seg * 1000).toLong()))
        return "${Geo.fmt(falta)} · $tempo · chegada $chegada"
    }

    private fun mostrarRotaInteira(r: RotaPronta) {
        val m = map ?: return
        seguir = false; atualizarBotoes()
        val b = LatLngBounds.Builder()
        b.include(LatLng(lat, lon)); b.include(LatLng(r.destLat, r.destLon))
        var i = 0
        while (i < r.lats.size) { b.include(LatLng(r.lats[i], r.lons[i])); i += maxOf(1, r.lats.size / 50) }
        val d = resources.displayMetrics.density
        try {
            // vista de cima (sem inclinação), com espaço para o cartão da rota embaixo
            val pad = intArrayOf((50 * d).toInt(), (100 * d).toInt(), (110 * d).toInt(), (200 * d).toInt())
            val cam = m.getCameraForLatLngBounds(b.build(), pad, 0.0, 0.0)
            if (cam != null) m.animateCamera(CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(cam.target).zoom(cam.zoom).tilt(0.0).bearing(0.0).build()), 800)
        } catch (_: Exception) {}
    }

    private fun desenharRota() {
        val st = estilo ?: return
        val r = rota
        val fonte = st.getSourceAs<GeoJsonSource>("rota") ?: return
        fracDesenhada = -1.0; setaDesenhada = -2
        apagarPercorrido(0.0)
        desenharSeta(null)
        if (r == null) { fonte.setGeoJson(FeatureCollection.fromFeatures(emptyList())); return }
        val pts = ArrayList<Point>(r.lats.size)
        for (i in r.lats.indices) pts += Point.fromLngLat(r.lons[i], r.lats[i])
        fonte.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(pts)))
    }

    /** Some com o trecho já percorrido da linha azul (só muda a cor, sem mandar a linha de novo). */
    private fun apagarPercorrido(frac: Double) {
        val st = estilo ?: return
        if (Math.abs(frac - fracDesenhada) < 0.0015 && fracDesenhada >= 0) return
        fracDesenhada = frac
        val f = frac.coerceIn(0.0, 0.9999).coerceAtLeast(0.00001)
        val transp = Expression.color(Color.TRANSPARENT)
        for ((camada, cor) in listOf("rota-linha" to EstiloMapa.corRota(noite), "rota-borda" to EstiloMapa.corRotaBorda(noite))) {
            val c = Expression.color(Color.parseColor(cor))
            st.getLayerAs<LineLayer>(camada)?.setProperties(PropertyFactory.lineGradient(
                Expression.step(Expression.lineProgress(), if (frac > 0) transp else c, Expression.stop(f, c))))
        }
    }

    /** Seta branca em cima da rota mostrando para onde virar na próxima manobra. */
    private fun desenharSeta(i: Instrucao?) {
        val st = estilo ?: return
        val linha = st.getSourceAs<GeoJsonSource>("seta") ?: return
        val ponta = st.getSourceAs<GeoJsonSource>("seta-ponta") ?: return
        val r = rota
        if (i == null || r == null || i.tipo == Manobra.CHEGADA) {
            linha.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            ponta.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            return
        }
        val pts = r.trecho(i.aoLongo - 28, i.aoLongo + 22)
        if (pts.size < 2) return
        linha.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(pts.map { Point.fromLngLat(it[1], it[0]) })))
        val a = pts[pts.size - 2]; val b = pts.last()
        val f = Feature.fromGeometry(Point.fromLngLat(b[1], b[0]))
        f.addNumberProperty("r", Geo.bearing(a[0], a[1], b[0], b[1]))
        ponta.setGeoJson(f)
    }

    private fun atualizarDesenhoDaRota(g: Guia) {
        if (g.rota.total > 0) apagarPercorrido(g.feito / g.rota.total)
        val p = g.proxima
        val idx = if (p == null) -1 else g.rota.instrucoes.indexOf(p)
        // a seta aparece a partir de 600 m da manobra
        val mostrar = p != null && p.aoLongo - g.feito < 600 && p.tipo != Manobra.RETO
        val alvo = if (mostrar) idx else -1
        if (alvo != setaDesenhada) { setaDesenhada = alvo; desenharSeta(if (mostrar) p else null) }
    }

    private fun iniciarNavegacao() {
        val r = rota ?: return
        destino?.let { guardarRecente(it) }
        navegando = true
        ajustarCartao()
        routePanel.visibility = View.GONE
        guia = Guia(r, { som.preparar(it) }) { falarRota(it) }
        seguir = true; atualizarBotoes()
        if (sim.ativo) sim.seguirRota(r.lats, r.lons, r.acum)
        val p = r.instrucoes.first()
        falarRota(p.fala(p.aoLongo))
        guia?.jaAnunciada(p)
        atualizarNomeRua()
    }

    private fun falarRota(t: String) { android.util.Log.i("LobVoz", t); som.falar(t, "rota"); mostrarLegenda(t) }

    private fun encerrarRota(avisarUsuario: Boolean) {
        val estava = navegando
        navegando = false; guia = null; rota = null; destino = null
        routePanel.visibility = View.GONE
        if (sim.ativo) sim.pararRota()
        desenharRota()
        streetIcon.rotation = 0f
        streetIcon.setImageResource(R.drawable.ic_arrow_up)
        ajustarCartao()
        atualizarBotoes()
        if (avisarUsuario && estava) avisar("Rota encerrada")
        atualizarNomeRua()
    }

    /** Durante a rota o cartão fica mais largo, para caber a instrução inteira. */
    /**
     * Encaixa os painéis no tamanho da tela. Multimídias variam muito: 800x480, 1024x600, 1280x720, larga (1920x720), em pé (768x1024)...
     * Tudo em dp, então vale para qualquer resolução e densidade.
     */
    private fun ajustarTela() {
        val d = resources.displayMetrics.density
        val larg = resources.configuration.screenWidthDp
        val alt = resources.configuration.screenHeightDp
        fun View.margens(topo: Int? = null, direita: Int? = null, largura: Int? = null) {
            val lp = layoutParams as android.widget.FrameLayout.LayoutParams
            topo?.let { lp.topMargin = (it * d).toInt() }
            direita?.let { lp.marginEnd = (it * d).toInt() }
            largura?.let { lp.width = (it * d).toInt() }
            layoutParams = lp
        }
        // botões: encolhem quando a tela é baixa demais para os sete
        val botao = ((alt - 14 - 8 - 12) / 7 - 2).coerceIn(34, 46)
        for (i in 0 until sideButtons.childCount) {
            val b = sideButtons.getChildAt(i)
            b.layoutParams = b.layoutParams.apply { width = (46 * d).toInt(); height = (botao * d).toInt() }
            val pv = if (botao < 46) 6 else 11
            if (b is ImageButton) b.setPadding((11 * d).toInt(), (pv * d).toInt(), (11 * d).toInt(), (pv * d).toInt()) else b.setPadding(0, 0, 0, 0)
        }
        val topoBotoes = alt - 14 - 8 - 7 * (botao + 2)
        val estreita = larg < 660   // tela em pé: o cartão da rua desce para baixo do relógio
        val topoAviso = if (estreita) 154 else 58
        val direitaAviso = if (topoBotoes < topoAviso + 86) 74 else 12  // os avisos nunca ficam embaixo dos botões
        streetCard.margens(topo = if (estreita) 56 else 12)
        alertCard.margens(topo = topoAviso, direita = direitaAviso)
        rodizioCard.margens(topo = topoAviso, direita = direitaAviso)
        searchPanel.margens(largura = minOf(480, larg - 24))
        routePanel.margens(largura = minOf(440, larg - 24))
        menuPanel.margens(largura = minOf(300, larg - 86))
        caption.maxWidth = (minOf(460, larg - 160) * d).toInt()
        ajustarCartao()
    }

    override fun onConfigurationChanged(novo: android.content.res.Configuration) {
        super.onConfigurationChanged(novo)
        if (iniciado) { ajustarTela(); telaCheia() }
    }

    private fun ajustarCartao() {
        val d = resources.displayMetrics.density
        val larg = resources.configuration.screenWidthDp
        val lp = streetCard.layoutParams
        // em tela deitada, sobra espaço para o relógio à direita (uns 215 dp)
        val cabe = if (larg < 660) larg - 24 else larg - 12 - 215
        lp.width = (minOf(if (navegando) 430 else 300, cabe) * d).toInt()
        streetCard.layoutParams = lp
        streetName.maxLines = if (navegando) 2 else 1
        streetName.textSize = if (navegando) 19f else 21f
    }

    private fun mostrarProximaManobra(g: Guia) {
        val p = g.proxima
        if (p == null || g.chegou) {
            streetName.text = "Você chegou"
            streetSub.text = g.rota.destinoNome
            streetIcon.rotation = 0f
            return
        }
        val dist = p.aoLongo - g.feito
        streetName.text = "${Geo.fmt(dist)} · ${p.acao()}"
        val rua = if (p.tipo == Manobra.CHEGADA) p.rua else p.rua.ifEmpty { "" }
        streetSub.text = (if (rua.isNotEmpty()) "$rua · " else "") + resumoRota(g.rota, g.falta)
        streetIcon.rotation = when (p.tipo) {
            Manobra.LEVE_DIR, Manobra.SAIDA_DIR -> 40f
            Manobra.DIR -> 90f
            Manobra.FORTE_DIR -> 135f
            Manobra.LEVE_ESQ, Manobra.SAIDA_ESQ -> -40f
            Manobra.ESQ -> -90f
            Manobra.FORTE_ESQ -> -135f
            Manobra.RETORNO -> 180f
            Manobra.ROTATORIA -> 45f
            else -> 0f
        }
    }

    // =====================================================================
    // Dia / noite e aparência
    private fun calcularNoite(): Boolean {
        return when (prefs.getInt("modoNoite", 0)) {
            1 -> false
            2 -> true
            else -> { val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); hr >= 18 || hr < 6 }
        }
    }

    private fun trocarNoite(n: Boolean) {
        if (n == noite) return
        noite = n
        aplicarTema()
        carregarEstilo()
    }

    private fun aplicarTema() {
        val txt = Color.parseColor(if (noite) "#EAF2FF" else "#13202F")
        val mudo = Color.parseColor(if (noite) "#93A6C4" else "#55637A")
        for (v in listOf<View>(statusPill, alertCard, sideButtons, caption, toast, markPanel, menuPanel, searchPanel, routePanel))
            v.background = Desenhos.vidro(this, noite)
        alertBarBg.background = Desenhos.redondo(Color.argb(60, 127, 127, 127), 3 * resources.displayMetrics.density)
        for (t in listOf(clock, alertTitle, caption, toast, btn3d, routeTitle, searchField, findViewById<TextView>(R.id.routeCancel), findViewById<TextView>(R.id.routeSave), findViewById<TextView>(R.id.menuPlaca), findViewById<TextView>(R.id.menuFundo), findViewById<TextView>(R.id.menuVoz))) t.setTextColor(txt)
        for (t in listOf(gpsStatus, alertDist, attribution, menuInfo, findViewById<TextView>(R.id.markTitle), routeInfo, searchMsg)) t.setTextColor(mudo)
        searchField.setHintTextColor(mudo)
        findViewById<ImageButton>(R.id.searchClose).setColorFilter(txt)
        for (id in listOf(R.id.markRadar, R.id.markBump, R.id.markPolice, R.id.menuSync, R.id.menuSim, R.id.menuLink, R.id.menuPlaca, R.id.menuFundo, R.id.menuVoz, R.id.menuMap, R.id.menuClose))
            findViewById<TextView>(id).setTextColor(txt)
        for (b in listOf(btnNight, btnSound, btnMark, btnMenu, btnSearch)) b.setColorFilter(txt)
        btnMark.setColorFilter(Color.parseColor("#BA7517"))
        speedView.noite = noite
        btnNight.setImageResource(if (noite) R.drawable.ic_sun else R.drawable.ic_moon)
        atualizarBotoes()
    }

    private fun atualizarBotoes() {
        val txt = Color.parseColor(if (noite) "#EAF2FF" else "#13202F")
        btn3d.text = if (modo3d) "2D" else "3D"
        btnSound.setImageResource(if (som.vozLigada) R.drawable.ic_volume else R.drawable.ic_volume_off)
        btnCenter.setColorFilter(if (seguir) txt else Color.parseColor("#2F80ED"))
        btnCenter.alpha = if (seguir) 0.55f else 1f
        btnSearch.setImageResource(if (navegando || routePanel.visibility == View.VISIBLE) R.drawable.ic_close else R.drawable.ic_search)
    }

    private fun mostrarLegenda(t: String) {
        caption.text = "Voz: $t"
        caption.animate().cancel()
        caption.alpha = 1f
        caption.animate().alpha(0f).setStartDelay(3600).setDuration(400).start()
    }

    private fun avisar(t: String) {
        toast.text = t
        toast.animate().cancel()
        toast.alpha = 1f
        toast.animate().alpha(0f).setStartDelay(2300).setDuration(300).start()
    }

    // =====================================================================
    // Ciclo de vida do mapa
    override fun onStart() {
        super.onStart()
        if (!iniciado) return
        visivel = true; pararAoSair = false
        mapView.onStart()
        soltarWake()
        if (pausado) { pausado = false; h.post(tique); iniciarGps() }
        if (map != null) ligarQuadros()
    }
    override fun onResume() { super.onResume(); if (iniciado) { mapView.onResume(); telaCheia() } }
    override fun onPause() { super.onPause(); if (iniciado) mapView.onPause() }
    override fun onStop() {
        super.onStop()
        if (!iniciado) return
        visivel = false
        mapView.onStop()
        // escondido, o mapa não desenha nada: só o GPS, os avisos e a voz continuam
        Choreographer.getInstance().removeFrameCallback(quadro)
        if (isFinishing) return
        ultMovimento = System.currentTimeMillis()
        if (segundoPlano() && !pararAoSair && temPermissaoGps()) segurarWake() else pausar()
    }

    private fun segundoPlano() = prefs.getBoolean("segundoPlano", true)
    private fun temPermissaoGps() = Build.VERSION.SDK_INT < 23 ||
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun ligarServico() {
        if (!segundoPlano() || !temPermissaoGps()) return
        ServicoAvisos.aoParar = {
            if (visivel) { pararAoSair = true; ServicoAvisos.encerrar(); avisar("Os avisos param quando você sair do app") }
            else pausar()
        }
        ServicoAvisos.iniciar(this)
    }

    /** Desliga GPS, avisos e voz até a pessoa abrir o app de novo. */
    private fun pausar() {
        if (pausado) return
        pausado = true
        h.removeCallbacks(tique)
        if (sim.ativo) { sim.parar(); temPosicao = false; ultimaLoc = null }
        try { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(ouvinteGps) } catch (_: Exception) {}
        ServicoAvisos.encerrar()
        soltarWake()
        android.util.Log.i("LobFundo", "avisos pausados")
    }

    private fun segurarWake() {
        if (wake?.isHeld == true) return
        wake = (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "lob:avisos")
            .also { it.setReferenceCounted(false); it.acquire(12 * 3600_000L) }
    }
    private fun soltarWake() { try { wake?.takeIf { it.isHeld }?.release() } catch (_: Exception) {} }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!iniciado) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        when {
            searchPanel.visibility == View.VISIBLE -> fecharBusca()
            menuPanel.visibility == View.VISIBLE -> menuPanel.visibility = View.GONE
            markPanel.visibility == View.VISIBLE -> markPanel.visibility = View.GONE
            // voltar não fecha: vai para trás e os avisos continuam
            segundoPlano() -> moveTaskToBack(true)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }
    override fun onLowMemory() { super.onLowMemory(); if (iniciado) mapView.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); if (iniciado) mapView.onSaveInstanceState(outState) }
    override fun onDestroy() {
        super.onDestroy()
        if (!iniciado) return
        Choreographer.getInstance().removeFrameCallback(quadro)
        ServicoAvisos.aoParar = null
        ServicoAvisos.encerrar()
        soltarWake()
        h.removeCallbacksAndMessages(null)
        sim.parar()
        try { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(ouvinteGps) } catch (_: Exception) {}
        som.desligar()
        mapView.onDestroy()
    }
}
