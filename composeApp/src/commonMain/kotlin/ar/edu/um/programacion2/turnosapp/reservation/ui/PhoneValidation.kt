package ar.edu.um.programacion2.turnosapp.reservation.ui

/** Lo más largo que acepta turnos en `phoneNumber`, tal como se escribió (`@Size(max = 40)` de `SubmitPhoneRequest`). */
const val PHONE_MAX_LENGTH = 40

/**
 * Los separadores que quitan turnos y la cátedra antes de validar (contrato §15.5): espacios, guiones, paréntesis y
 * puntos. Los espacios son los de `\s` en Java, escritos uno por uno: en Android, `\s` también acepta espacios Unicode
 * que turnos no quita, y la app aceptaría un teléfono que turnos rechaza.
 */
private val PHONE_SEPARATORS = Regex("[ \\t\\n\\u000B\\f\\r\\-().]")

/** El formato que exigen turnos y la cátedra, ya sin separadores. `[0-9]` y no `\d`, por la misma razón. */
private val VALID_PHONE = Regex("^\\+?[0-9]{7,15}$")

/**
 * Si turnos aceptaría el teléfono escrito (CU-08, paso 1), con la misma regla que su `PhoneNumber.of`. La app manda lo
 * escrito, no lo normalizado: esto solo evita un pedido que turnos rechazaría.
 */
fun isValidPhone(raw: String): Boolean =
    raw.length <= PHONE_MAX_LENGTH && VALID_PHONE.matches(raw.replace(PHONE_SEPARATORS, ""))
