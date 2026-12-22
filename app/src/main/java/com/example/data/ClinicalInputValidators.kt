package com.example.data

object ClinicalInputValidators {

    const val MAX_NAME_LENGTH = 80
    const val MAX_ORIGINE_LENGTH = 100
    const val MAX_DOSSIER_LENGTH = 40
    const val MIN_PHONE_DIGITS = 8
    const val MAX_PHONE_DIGITS = 15
    const val MAX_LOCALISATION_LENGTH = 120
    const val MAX_TECHNIQUE_LENGTH = 60
    const val MAX_ROOM_LENGTH = 80
    const val MAX_WORKSPACE_NAME_LENGTH = 80
    const val MAX_NOTES_LENGTH = 500
    const val MAX_FRACTION_DIGITS = 3
    const val MAX_DOSE_LENGTH = 6

    private val alphaSpaceRegex = Regex("^[\\p{L}]+( [\\p{L}]+)*$")
    private val phoneDigitsRegex = Regex("^[0-9]{$MIN_PHONE_DIGITS,$MAX_PHONE_DIGITS}$")
    private val dossierRegex = Regex("^[A-Za-z0-9\\-/]{1,$MAX_DOSSIER_LENGTH}$")
    private val localisationRegex = Regex("^[\\p{L}0-9/]+( [\\p{L}0-9/]+)*$")
    private val techniqueRegex = Regex("^[\\p{L}0-9\\-]+( [\\p{L}0-9\\-]+)*$")
    private val roomNameRegex = Regex("^[\\p{L}0-9()]+( [\\p{L}0-9()]+)*$")
    private val workspaceNameRegex = Regex("^[\\p{L}0-9'()\\-]+( [\\p{L}0-9'()\\-]+)*$")

    fun collapseSpaces(raw: String): String =
        raw.trim().replace(Regex(" {2,}"), " ")

    /**
     * Keeps only Unicode alphabetic letters and single spaces (no digits, no symbols).
     */
    fun filterAlphaSpace(raw: String, maxLength: Int = MAX_NAME_LENGTH): String {
        val out = StringBuilder(minOf(raw.length, maxLength))
        var lastWasSpace = true
        for (ch in raw) {
            if (out.length >= maxLength) break
            when {
                ch.isLetter() -> {
                    out.append(ch)
                    lastWasSpace = false
                }
                ch == ' ' && !lastWasSpace -> {
                    out.append(' ')
                    lastWasSpace = true
                }
            }
        }
        return out.toString()
    }

    /**
     * Keeps only ASCII digits 0-9.
     */
    fun filterDigitsOnly(raw: String, maxLength: Int = MAX_PHONE_DIGITS): String {
        val out = StringBuilder(minOf(raw.length, maxLength))
        for (ch in raw) {
            if (out.length >= maxLength) break
            if (ch in '0'..'9') {
                out.append(ch)
            }
        }
        return out.toString()
    }

    /**
     * Keeps only alphanumeric characters, '-', and '/', uppercased.
     */
    fun filterDossierCode(raw: String, maxLength: Int = MAX_DOSSIER_LENGTH): String {
        val out = StringBuilder(minOf(raw.length, maxLength))
        for (ch in raw) {
            if (out.length >= maxLength) break
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '/') {
                out.append(ch.uppercaseChar())
            }
        }
        return out.toString()
    }

    /**
     * Keeps digits and at most one decimal separator ('.' or ','), up to 2 fraction digits.
     */
    fun filterDecimalNumber(raw: String, maxLength: Int = MAX_DOSE_LENGTH): String {
        val out = StringBuilder(minOf(raw.length, maxLength))
        var hasSeparator = false
        var decimalsCount = 0
        for (ch in raw) {
            if (out.length >= maxLength) break
            when {
                ch in '0'..'9' -> {
                    if (hasSeparator && decimalsCount >= 2) continue
                    out.append(ch)
                    if (hasSeparator) decimalsCount++
                }
                (ch == '.' || ch == ',') && !hasSeparator && out.isNotEmpty() -> {
                    out.append('.')
                    hasSeparator = true
                }
            }
        }
        return out.toString()
    }

    /**
     * Keeps only digits 0-9 and at most one ':' (max length 5 for HH:mm).
     */
    fun filterTimeSlot(raw: String): String {
        val out = StringBuilder(5)
        var hasColon = false
        for (ch in raw) {
            if (out.length >= 5) break
            when {
                ch in '0'..'9' -> {
                    if (!hasColon && out.length == 2) {
                        out.append(':')
                        hasColon = true
                        if (out.length >= 5) break
                    }
                    out.append(ch)
                }
                ch == ':' && !hasColon && out.length in 1..2 -> {
                    out.append(':')
                    hasColon = true
                }
            }
        }
        return out.toString()
    }

    /**
     * Keeps Unicode letters, digits, '/', and single spaces (e.g., "ORL / Cavum", "Sein gauche").
     */
    fun filterLocalisation(raw: String, maxLength: Int = MAX_LOCALISATION_LENGTH): String =
        filterWithAllowedSymbols(raw, maxLength) { it == '/' }

    /**
     * Keeps Unicode letters, digits, '-', and single spaces (e.g., "3D-CRT", "VMAT").
     */
    fun filterTechnique(raw: String, maxLength: Int = MAX_TECHNIQUE_LENGTH): String =
        filterWithAllowedSymbols(raw, maxLength) { it == '-' }

    /**
     * Keeps Unicode letters, digits, '(', ')', and single spaces (e.g., "Accélérateur 1 (LINAC 1)").
     */
    fun filterRoomName(raw: String, maxLength: Int = MAX_ROOM_LENGTH): String =
        filterWithAllowedSymbols(raw, maxLength) { it == '(' || it == ')' }

    /**
     * Keeps Unicode letters, digits, '\'', '(', ')', '-', and single spaces for department names.
     */
    fun filterWorkspaceName(raw: String, maxLength: Int = MAX_WORKSPACE_NAME_LENGTH): String =
        filterWithAllowedSymbols(raw, maxLength) { it == '\'' || it == '(' || it == ')' || it == '-' }

    /**
     * Strips whitespace and control characters from email inputs.
     */
    fun filterEmailInput(raw: String, maxLength: Int = 120): String =
        raw.filter { !it.isWhitespace() && !it.isISOControl() }.take(maxLength)

    /**
     * Strips control characters (keeps newlines for multi-line notes).
     */
    fun stripControlChars(raw: String, maxLength: Int = MAX_NOTES_LENGTH): String {
        val out = StringBuilder(minOf(raw.length, maxLength))
        for (ch in raw) {
            if (out.length >= maxLength) break
            if (ch == '\n' || ch == '\r' || !ch.isISOControl()) {
                out.append(ch)
            }
        }
        return out.toString()
    }

    private fun filterWithAllowedSymbols(
        raw: String,
        maxLength: Int,
        isAllowedSymbol: (Char) -> Boolean
    ): String {
        val out = StringBuilder(minOf(raw.length, maxLength))
        var lastWasSpace = true
        for (ch in raw) {
            if (out.length >= maxLength) break
            when {
                ch.isLetter() || ch in '0'..'9' || isAllowedSymbol(ch) -> {
                    out.append(ch)
                    lastWasSpace = false
                }
                ch == ' ' && !lastWasSpace -> {
                    out.append(' ')
                    lastWasSpace = true
                }
            }
        }
        return out.toString()
    }

    fun isValidPersonName(value: String): Boolean =
        value.length in 1..MAX_NAME_LENGTH && alphaSpaceRegex.matches(value)

    fun isValidOptionalOrigin(value: String): Boolean =
        value.isEmpty() || (value.length <= MAX_ORIGINE_LENGTH && alphaSpaceRegex.matches(value))

    fun isValidOptionalPhone(value: String): Boolean =
        value.isEmpty() || phoneDigitsRegex.matches(value)

    fun isValidOptionalDossier(value: String): Boolean =
        value.isEmpty() || dossierRegex.matches(value)

    fun isValidLocalisation(value: String): Boolean =
        value.length in 1..MAX_LOCALISATION_LENGTH && localisationRegex.matches(value)

    fun isValidTechnique(value: String): Boolean =
        value.length in 1..MAX_TECHNIQUE_LENGTH && techniqueRegex.matches(value)

    fun isValidRoomName(value: String): Boolean =
        value.length in 1..MAX_ROOM_LENGTH && roomNameRegex.matches(value)

    fun isValidWorkspaceName(value: String): Boolean =
        value.length in 1..MAX_WORKSPACE_NAME_LENGTH && workspaceNameRegex.matches(value)
}
