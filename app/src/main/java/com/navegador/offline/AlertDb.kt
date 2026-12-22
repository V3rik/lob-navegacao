package com.navegador.offline

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Tipos de alerta. */
object Tipo {
    const val RADAR = "radar"
    const val LOMBADA = "lombada"
    const val POLICIA = "policia"
}

data class Alerta(
    val id: Long,
    val tipo: String,
    val lat: Double,
    val lon: Double,
    val limite: Int?,      // km/h do radar, se conhecido
    val direcao: Double?,  // sentido que o radar fiscaliza (graus), se conhecido
    val origem: String     // "osm" ou "usuario"
)

/** Trecho de rua com limite de velocidade conhecido. pts = lat,lon,lat,lon... */
class Via(val id: Long, val limite: Int, val mao: Boolean, val nome: String?, val pts: DoubleArray)

/**
 * Banco local (SQLite) com radares, lombadas, postos policiais e limites de velocidade.
 * Tudo fica salvo no aparelho e funciona sem internet; a sincronização só acrescenta/atualiza.
 */
class AlertDb(ctx: Context) : SQLiteOpenHelper(ctx, "alertas.db", null, 1) {

    // Leitura e gravação ao mesmo tempo, sem travar a tela durante a sincronização
    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE alertas(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                osm_id TEXT UNIQUE,
                tipo TEXT NOT NULL,
                lat REAL NOT NULL, lon REAL NOT NULL,
                limite INTEGER, direcao REAL,
                origem TEXT NOT NULL,
                criado INTEGER NOT NULL)"""
        )
        db.execSQL("CREATE INDEX alertas_pos ON alertas(lat, lon)")
        db.execSQL(
            """CREATE TABLE vias(
                id INTEGER PRIMARY KEY,
                limite INTEGER NOT NULL, mao INTEGER NOT NULL, nome TEXT,
                minlat REAL, maxlat REAL, minlon REAL, maxlon REAL,
                geom TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX vias_box ON vias(minlat, maxlat)")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun salvarOsm(lista: List<Alerta>, osmIds: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val agora = System.currentTimeMillis()
            for ((i, a) in lista.withIndex()) {
                val cv = ContentValues().apply {
                    put("osm_id", osmIds[i]); put("tipo", a.tipo); put("lat", a.lat); put("lon", a.lon)
                    if (a.limite != null) put("limite", a.limite) else putNull("limite")
                    if (a.direcao != null) put("direcao", a.direcao) else putNull("direcao")
                    put("origem", "osm"); put("criado", agora)
                }
                db.insertWithOnConflict("alertas", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun marcar(tipo: String, lat: Double, lon: Double, direcao: Double?): Long {
        val cv = ContentValues().apply {
            put("tipo", tipo); put("lat", lat); put("lon", lon)
            if (direcao != null) put("direcao", direcao) else putNull("direcao")
            put("origem", "usuario"); put("criado", System.currentTimeMillis())
        }
        return writableDatabase.insert("alertas", null, cv)
    }

    fun perto(lat: Double, lon: Double, raio: Double): List<Alerta> {
        val dla = Geo.degLat(raio); val dlo = Geo.degLon(raio, lat)
        val out = ArrayList<Alerta>()
        readableDatabase.rawQuery(
            "SELECT id,tipo,lat,lon,limite,direcao,origem FROM alertas WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?",
            arrayOf((lat - dla).toString(), (lat + dla).toString(), (lon - dlo).toString(), (lon + dlo).toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Alerta(
                        c.getLong(0), c.getString(1), c.getDouble(2), c.getDouble(3),
                        if (c.isNull(4)) null else c.getInt(4),
                        if (c.isNull(5)) null else c.getDouble(5),
                        c.getString(6)
                    )
                )
            }
        }
        return out
    }

    fun salvarVias(vias: List<Via>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (v in vias) {
                var mnLa = 90.0; var mxLa = -90.0; var mnLo = 180.0; var mxLo = -180.0
                val sb = StringBuilder()
                var i = 0
                while (i < v.pts.size) {
                    val la = v.pts[i]; val lo = v.pts[i + 1]
                    if (la < mnLa) mnLa = la; if (la > mxLa) mxLa = la
                    if (lo < mnLo) mnLo = lo; if (lo > mxLo) mxLo = lo
                    if (sb.isNotEmpty()) sb.append(';')
                    sb.append(String.format(java.util.Locale.US, "%.6f,%.6f", la, lo))
                    i += 2
                }
                val cv = ContentValues().apply {
                    put("id", v.id); put("limite", v.limite); put("mao", if (v.mao) 1 else 0); put("nome", v.nome)
                    put("minlat", mnLa); put("maxlat", mxLa); put("minlon", mnLo); put("maxlon", mxLo)
                    put("geom", sb.toString())
                }
                db.insertWithOnConflict("vias", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun viasPerto(lat: Double, lon: Double, raio: Double): List<Via> {
        val dla = Geo.degLat(raio); val dlo = Geo.degLon(raio, lat)
        val out = ArrayList<Via>()
        readableDatabase.rawQuery(
            "SELECT id,limite,mao,nome,geom FROM vias WHERE minlat <= ? AND maxlat >= ? AND minlon <= ? AND maxlon >= ?",
            arrayOf((lat + dla).toString(), (lat - dla).toString(), (lon + dlo).toString(), (lon - dlo).toString())
        ).use { c ->
            while (c.moveToNext()) {
                val partes = c.getString(4).split(';')
                val pts = DoubleArray(partes.size * 2)
                for ((i, p) in partes.withIndex()) {
                    val k = p.indexOf(',')
                    pts[i * 2] = p.substring(0, k).toDouble()
                    pts[i * 2 + 1] = p.substring(k + 1).toDouble()
                }
                out.add(Via(c.getLong(0), c.getInt(1), c.getInt(2) == 1, c.getString(3), pts))
            }
        }
        return out
    }

    fun contagem(): Map<String, Int> {
        val m = HashMap<String, Int>()
        readableDatabase.rawQuery("SELECT tipo, COUNT(*) FROM alertas GROUP BY tipo", null).use { c ->
            while (c.moveToNext()) m[c.getString(0)] = c.getInt(1)
        }
        readableDatabase.rawQuery("SELECT COUNT(*) FROM vias", null).use { c -> if (c.moveToFirst()) m["vias"] = c.getInt(0) }
        return m
    }

    fun meta(k: String): String? =
        readableDatabase.rawQuery("SELECT v FROM meta WHERE k=?", arrayOf(k)).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun setMeta(k: String, v: String) {
        writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
}
