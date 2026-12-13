package com.enrp.game.core

/**
 * ENDLESS: values the game itself knows about this player (native, java_systems/HUD.cpp).
 * Used where the server's packet may not carry them, so the UI never falls back to 0.
 */
object LocalPlayerInfo {
    @JvmStatic private external fun nativeLocalMoney(): Int
    @JvmStatic private external fun nativeLocalPlayerId(): Int

    /** cash in hand, same value as the HUD money pill (CHUD::iLocalMoney) */
    fun money(): Int = try { nativeLocalMoney() } catch (e: UnsatisfiedLinkError) { 0 }

    /** in-game player ID (the one /id and the TAB list show), -1 while not connected */
    fun playerId(): Int = try { nativeLocalPlayerId() } catch (e: UnsatisfiedLinkError) { -1 }
}
