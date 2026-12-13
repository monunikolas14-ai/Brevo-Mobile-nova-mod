package com.enrp.launcher.domain.messages;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum InfoMessage {
    CONNECTION_TO_LAST_SERVER("Connecting to your last server…"),
    CONNECTION_TO_SELECT_SERVER("Connecting to %s…"),
    SERVER_SELECTED("Server selected. Tap PLAY to start."),
    INSTALL_GAME_FIRST("Install the game files first"),
    GAME_FILES_VALID("Game files are up to date"),
    SETTINGS_ALREADY_DEFAULT("Default settings are already in use"),
    DOWNLOAD_SUCCESS_INPUT_YOUR_NICKNAME("Game installed. Enter your name to continue."),
    DOWNLOAD_SUCCESS_SELECT_SERVER("Game installed. Select a server to continue."),
    REINSTALL_GAME_QUESTION("Reinstall the game?"),
    RESET_SETTINGS_QUESTION("Reset game settings?"),
    APPROVE_INSTALL("Confirm the installation");

    private final String text;

    public static String createConnectToSelectServerMessage(String serverName) {
        return String.format(
                CONNECTION_TO_SELECT_SERVER.getText(),
                serverName
        );
    }
}
