package com.enrp.laucnher.validators

import kotlin.text.Regex

object NicknameValidator {

    private val NICKNAME_REGEX = Regex("^[A-Z][a-z]{1,21}_[A-Z][a-z]{1,21}$")
    private val NAME_PART_REGEX = Regex("^[A-Z][a-z]+$")

    fun validateNickname(nickname: String): Pair<Boolean, String> {
        val length = nickname.length
        if (length < 5 || length >= 25) {
            return Pair(false, "The name must be 5 to 24 characters long")
        }

        if (!NICKNAME_REGEX.matches(nickname)) {
            return Pair(false, "Use the format Name_Surname\nwith English letters only")
        }

        return Pair(true, "OK")
    }

    fun validateNamePart(namePart: String): Pair<Boolean, String> {
        if (namePart.length < 2) {
            return Pair(false, "Each part of the name must have at least 2 letters")
        }

        if (!NAME_PART_REGEX.matches(namePart)) {
            return Pair(false, "Each part must start with a capital letter and contain only letters")
        }

        return Pair(true, "OK")
    }
}