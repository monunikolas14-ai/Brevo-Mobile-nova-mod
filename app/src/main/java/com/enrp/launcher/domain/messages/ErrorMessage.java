package com.enrp.launcher.domain.messages;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorMessage {
    NICKNAME_IS_EMPTY("Enter a name"),
    EMAIL_IS_EMPTY("Enter your e-mail"),
    DONATE_SUM_IS_EMPTY("Enter an amount"),
    SERVER_NOT_SELECTED("Select a server"),
    NICKNAME_CONTAINS_DIGITS("The name must not contain numbers"),
    DONATE_SUM_CONTAINS_SYMBOLS_OTHER_DIGITS("The amount can only contain numbers"),
    NICKNAME_IS_TOO_LONG("The name must be shorter than 20 characters"),
    EMAIL_IS_TOO_LONG("The e-mail must be shorter than 100 characters"),
    NICKNAME_DOES_NOT_MATCH_PATTERN("Use the format \"Name_Surname\""),
    EMAIL_DOES_NOT_MATCH_PATTERN("Enter a valid e-mail, e.g. \"name@example.com\""),
    PASSWORD_IS_EMPTY("Enter your password"),
    PASSWORD_IS_TOO_LONG("The password must be shorter than 17 characters"),
    PASSWORD_IS_TOO_SHORT("The password must be at least 6 characters"),
    TEST_SERVER_PASSWORD_NOT_INPUT("Test server password is not set"),

    INPUT_NICKNAME_BEFORE_SERVER_CONNECT("Enter a name before connecting"),
    CAPTCHA_NOT_PASSED("Please confirm you are not a robot"),
    CAPTCHA_COMPLETING_PROBLEMS("Verification failed, please try again"),

    FIRSTLY_LOAD_GAME("Download the game files first"),

    FAILED_LOAD_LOADER_SLIDER_DATA("Could not load data"),
    APK_UPDATE_FILE_NOT_FOUND("Installation failed: file not found");


    private final String text;

}
