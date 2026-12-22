package com.navegador.offline

/**
 * Estilo do mapa (MapLibre) para arquivos PMTiles no esquema Protomaps (OpenStreetMap).
 * Dia e noite; à noite tudo fica escuro e suave, sem luzes fortes que ofusquem o motorista.
 */
object EstiloMapa {

    private class Cores(
        val fundo: String, val terra: String, val verde: String, val agua: String,
        val rodovia: String, val rodoviaBorda: String, val principal: String, val principalBorda: String,
        val local: String, val localBorda: String, val servico: String,
        val predio: String, val predioOpac: Double, val texto: String, val halo: String
    )

    private val DIA = Cores(
        fundo = "#e9eadf", terra = "#e9eadf", verde = "#cfe3b4", agua = "#a7cbe6",
        rodovia = "#f6c96b", rodoviaBorda = "#d39a3a", principal = "#ffffff", principalBorda = "#c3c9d2",
        local = "#ffffff", localBorda = "#d3d7dd", servico = "#f4f4f1",
        predio = "#ddd6c9", predioOpac = 0.92, texto = "#38404d", halo = "#ffffff"
    )

    private val NOITE = Cores(
        fundo = "#0f1522", terra = "#111827", verde = "#132419", agua = "#0b1a2c",
        rodovia = "#7a6234", rodoviaBorda = "#2a2316", principal = "#3d4860", principalBorda = "#1a2030",
        local = "#323c50", localBorda = "#161c28", servico = "#262e3e",
        predio = "#232a37", predioOpac = 0.8, texto = "#9aa6bb", halo = "#0b1020"
    )

    fun corRota(noite: Boolean) = if (noite) "#3E8BFF" else "#2F80ED"
    fun corRotaBorda(noite: Boolean) = if (noite) "#0B1A33" else "#1B4FA0"

    fun gerar(arquivoPmtiles: String?, noite: Boolean): String {
        val c = if (noite) NOITE else DIA
        val temMapa = arquivoPmtiles != null
        val camadas = ArrayList<String>()
        camadas += """{"id":"fundo","type":"background","paint":{"background-color":"${c.fundo}"}}"""

        if (temMapa) {
            camadas += """{"id":"terra","type":"fill","source":"pm","source-layer":"earth","paint":{"fill-color":"${c.terra}"}}"""
            camadas += """{"id":"cobertura","type":"fill","source":"pm","source-layer":"landcover",
                "filter":["in",["get","kind"],["literal",["forest","scrub","grassland"]]],
                "paint":{"fill-color":"${c.verde}","fill-opacity":0.6}}"""
            camadas += """{"id":"verde","type":"fill","source":"pm","source-layer":"landuse",
                "filter":["in",["get","kind"],["literal",["park","wood","forest","nature_reserve","grass","garden","golf_course","recreation_ground","cemetery","meadow","village_green","playground","pitch"]]],
                "paint":{"fill-color":"${c.verde}"}}"""
            camadas += """{"id":"agua","type":"fill","source":"pm","source-layer":"water","paint":{"fill-color":"${c.agua}"}}"""

            // Ruas: bordas primeiro, depois o preenchimento
            fun largura(pares: String) = """["interpolate",["exponential",1.6],["zoom"],$pares]"""
            val ruas = listOf(
                Triple("servico", """["==",["get","kind"],"other"]""", Triple(c.servico, c.localBorda, "14,0.5,16,3,18,10")),
                Triple("local", """["==",["get","kind"],"minor_road"]""", Triple(c.local, c.localBorda, "12,0.5,14,3,16,7,18,18")),
                Triple("principal", """["==",["get","kind"],"major_road"]""", Triple(c.principal, c.principalBorda, "7,0.5,10,1.6,13,4,15,8,18,24")),
                Triple("rodovia", """["==",["get","kind"],"highway"]""", Triple(c.rodovia, c.rodoviaBorda, "5,0.6,8,1.6,11,3,14,8,18,28"))
            )
            for ((nome, filtro, cfg) in ruas) {
                camadas += """{"id":"rua-$nome-borda","type":"line","source":"pm","source-layer":"roads","filter":$filtro,
                    "layout":{"line-cap":"round","line-join":"round"},
                    "paint":{"line-color":"${cfg.second}","line-width":${largura(cfg.third.split(',').chunked(2).joinToString(",") { "${it[0]},${it[1].toDouble() + 2.0}" })}}}"""
            }
            for ((nome, filtro, cfg) in ruas) {
                camadas += """{"id":"rua-$nome","type":"line","source":"pm","source-layer":"roads","filter":$filtro,
                    "layout":{"line-cap":"round","line-join":"round"},
                    "paint":{"line-color":"${cfg.first}","line-width":${largura(cfg.third)}}}"""
            }

            // Prédios em 3D
            camadas += """{"id":"predios","type":"fill-extrusion","source":"pm","source-layer":"buildings","minzoom":14,
                "paint":{"fill-extrusion-color":"${c.predio}",
                  "fill-extrusion-height":["interpolate",["linear"],["zoom"],14,0,15,["coalesce",["get","height"],7]],
                  "fill-extrusion-base":["coalesce",["get","min_height"],0],
                  "fill-extrusion-opacity":${c.predioOpac},
                  "fill-extrusion-vertical-gradient":true}}"""

            // Nomes das ruas e lugares
            camadas += """{"id":"nome-rua","type":"symbol","source":"pm","source-layer":"roads","minzoom":13,
                "filter":["has","name"],
                "layout":{"symbol-placement":"line","text-field":["get","name"],"text-font":["NotoSansRegular"],
                  "text-size":["interpolate",["linear"],["zoom"],13,10,17,14],"text-max-angle":30},
                "paint":{"text-color":"${c.texto}","text-halo-color":"${c.halo}","text-halo-width":1.6}}"""
            camadas += """{"id":"lugares","type":"symbol","source":"pm","source-layer":"places",
                "filter":["in",["get","kind"],["literal",["locality","neighbourhood","macrohood","region"]]],
                "layout":{"text-field":["get","name"],"text-font":["NotoSansMedium"],
                  "text-size":["match",["get","kind"],"locality",16,"region",15,12],"text-max-width":8},
                "paint":{"text-color":"${c.texto}","text-halo-color":"${c.halo}","text-halo-width":2}}"""
        }

        // Alertas e o carro (sempre presentes, mesmo sem arquivo de mapa)
        // Rota (linha azul com borda), embaixo dos alertas e do carro
        // (line-gradient com line-progress: o trecho já percorrido fica transparente sem redesenhar a linha)
        camadas += """{"id":"rota-borda","type":"line","source":"rota",
            "layout":{"line-join":"round","line-cap":"round"},
            "paint":{"line-gradient":["step",["line-progress"],"${corRotaBorda(noite)}",1,"${corRotaBorda(noite)}"],
              "line-width":["interpolate",["exponential",1.5],["zoom"],10,5,15,12,18,26]}}"""
        camadas += """{"id":"rota-linha","type":"line","source":"rota",
            "layout":{"line-join":"round","line-cap":"round"},
            "paint":{"line-gradient":["step",["line-progress"],"${corRota(noite)}",1,"${corRota(noite)}"],
              "line-width":["interpolate",["exponential",1.5],["zoom"],10,3,15,8,18,19]}}"""
        // Seta da próxima manobra, em cima da rota
        camadas += """{"id":"seta-borda","type":"line","source":"seta","minzoom":13,
            "layout":{"line-join":"round","line-cap":"round"},
            "paint":{"line-color":"#123E7C","line-width":["interpolate",["exponential",1.5],["zoom"],13,4,16,9,18,17]}}"""
        camadas += """{"id":"seta-linha","type":"line","source":"seta","minzoom":13,
            "layout":{"line-join":"round","line-cap":"round"},
            "paint":{"line-color":"#FFFFFF","line-width":["interpolate",["exponential",1.5],["zoom"],13,2,16,5,18,11]}}"""
        camadas += """{"id":"seta-ponta","type":"symbol","source":"seta-ponta","minzoom":13,
            "layout":{"icon-image":"seta","icon-rotate":["get","r"],"icon-rotation-alignment":"map",
              "icon-pitch-alignment":"map","icon-allow-overlap":true,"icon-ignore-placement":true,
              "icon-size":["interpolate",["linear"],["zoom"],13,0.35,16,0.6,18,1.0]}}"""
        // Lombadas são muitas: só aparecem bem de perto e menores, para não cobrir o mapa
        camadas += """{"id":"alertas-lombada","type":"symbol","source":"alertas","minzoom":16.8,
            "filter":["==",["get","t"],"lombada"],
            "layout":{"icon-image":["get","t"],"icon-allow-overlap":false,
              "icon-size":["interpolate",["linear"],["zoom"],16.8,0.45,18,0.6,19,0.75],"icon-anchor":"bottom"}}"""
        camadas += """{"id":"alertas","type":"symbol","source":"alertas",
            "filter":["!=",["get","t"],"lombada"],
            "layout":{"icon-image":["get","t"],"icon-allow-overlap":true,"icon-ignore-placement":true,
              "icon-size":["interpolate",["linear"],["zoom"],11,0.45,15,0.8,18,1.0],"icon-anchor":"bottom"}}"""
        camadas += """{"id":"carro","type":"symbol","source":"carro",
            "layout":{"icon-image":"carro","icon-rotate":["get","r"],"icon-rotation-alignment":"map",
              "icon-pitch-alignment":"map","icon-allow-overlap":true,"icon-ignore-placement":true,
              "icon-size":["interpolate",["linear"],["zoom"],10,0.55,16,0.85,19,1.1]}}"""

        val fonteMapa = if (temMapa)
            """"pm":{"type":"vector","url":"pmtiles://file://$arquivoPmtiles","attribution":"© OpenStreetMap"},"""
        else ""

        return """{
          "version":8,
          "name":"navegador-${if (noite) "noite" else "dia"}",
          "glyphs":"asset://fonts/{fontstack}/{range}.pbf",
          "sources":{
            $fonteMapa
            "alertas":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
            "rota":{"type":"geojson","lineMetrics":true,"data":{"type":"FeatureCollection","features":[]}},
            "seta":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
            "seta-ponta":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
            "carro":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}
          },
          "layers":[${camadas.joinToString(",\n")}]
        }"""
    }
}
