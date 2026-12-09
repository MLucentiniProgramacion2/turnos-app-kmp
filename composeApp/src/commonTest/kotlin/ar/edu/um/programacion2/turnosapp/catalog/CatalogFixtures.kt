package ar.edu.um.programacion2.turnosapp.catalog

/**
 * Cuerpos de `GET /api/sync/status` (CU-11). [REAL_SYNC_STATUS_BODY] es el real, medido contra el catálogo local: la
 * versión local igual a la publicada y el último error ya resuelto, con 6 decimales en los instantes.
 */
const val REAL_SYNC_STATUS_BODY =
    """{"localVersion":830,"inProgress":false,"lastSuccess":{"at":"2026-12-08T22:20:59.974222Z","path":"INCREMENTAL","trigger":"KAFKA"},""" +
        """"remote":{"version":830,"checkedAt":"2026-12-08T23:00:02.764715Z"},""" +
        """"lastError":{"at":"2026-12-08T21:06:38.272571Z","type":"REDIS_UNAVAILABLE","description":"Redis de la cátedra no respondió al leer la metadata después de 4 intentos: no se aplicó ningún cambio","resolved":true}}"""

/**
 * Un error vigente (`resolved: false`), que en vivo no sale: la versión publicada leída antes del error, más nueva que
 * la local, y una sincronización en curso. Armado con el ejemplo del contrato del catálogo.
 */
const val UNRESOLVED_SYNC_STATUS_BODY =
    """{"localVersion":12,"inProgress":true,"lastSuccess":{"at":"2026-11-04T12:00:00Z","path":"SNAPSHOT","trigger":"MANUAL"},""" +
        """"remote":{"version":14,"checkedAt":"2026-11-04T12:30:00Z"},""" +
        """"lastError":{"at":"2026-11-04T13:00:00Z","type":"LOCK_TIMEOUT","description":"Otra seguía en curso","resolved":false}}"""

/** Sin datos y sin ningún intento (3a del contrato del catálogo): todo en `null`. */
const val EMPTY_SYNC_STATUS_BODY =
    """{"localVersion":null,"inProgress":false,"lastSuccess":null,"remote":null,"lastError":null}"""

/** Valores que la app no conoce en los tres enums, y una clave nueva. */
const val UNKNOWN_VALUES_SYNC_STATUS_BODY =
    """{"localVersion":5,"inProgress":false,"lastSuccess":{"at":"2026-12-08T22:20:59Z","path":"PARTIAL","trigger":"WEBHOOK"},""" +
        """"remote":null,"lastError":{"at":"2026-12-08T21:00:00Z","type":"DISK_FULL","resolved":true},"nuevo":1}"""
