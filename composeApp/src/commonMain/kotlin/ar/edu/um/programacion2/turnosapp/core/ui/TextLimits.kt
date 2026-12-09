package ar.edu.um.programacion2.turnosapp.core.ui

/**
 * [text] recortado a [max] unidades UTF-16. `String.length` cuenta unidades UTF-16, igual que `@Size` de Java en los
 * servicios: el límite de la app y el del backend son la misma medida. Un emoji ocupa dos unidades (un par de
 * surrogates); si el corte cae entre las dos, se corta una antes para no dejar medio carácter al final.
 */
fun limitUtf16(text: String, max: Int): String {
    if (text.length <= max) return text
    val end = if (text[max - 1].isHighSurrogate()) max - 1 else max
    return text.substring(0, end)
}
