//
// Created on 28.10.2022.
//
#pragma once
#include "../util/CJavaWrapper.h"
#include "game/common.h"
#include "game/Entity/Ped/Ped.h"


class CHUD {
public:

    static void toggleAll(bool toggle, bool chat = true, bool onlyVisual = true);
    static void updateAmmo();
    static void toggleLockButton(bool toggle);

    static bool bIsShow;
    static int  iLocalMoney;
    static bool bIsShowEnterExitButt;
    static bool bIsShowLockButt;
    static bool bIsShowChat;
    static bool bIsGameKeyboardOpen;
    static bool bIsTouchCameraButt;
    static bool bIsCamEditGui;
    static bool bIsOnlyVisualOff;
    static jobject thiz;

    static void UpdateWanted();

    static void UpdateMoney();
    static bool bIsShowMafiaWar;

    static CVector2D radarBgPos1;
    static CVector2D radarBgPos2;

    // ENDLESS: glass joystick (Java). Written on the UI thread, read in pad.cpp on the game thread.
    static inline volatile float fJoyX = 0.0f;       // -1 left .. +1 right
    static inline volatile float fJoyY = 0.0f;       // -1 up   .. +1 down
    static inline volatile bool  bJoyActive = false;
    static inline volatile bool  bAltHeld = false;   // ENDLESS: Java ALT button (read in CPedSamp::GetKeys)
    static inline volatile bool  bControlsEnabled = true; // TogglePlayerControllable state of the local player

    // ENDLESS: tells Java (HudManager.onVehicleState) when the local player enters / leaves a vehicle,
    // so the floating joystick (on foot / heli / plane) and the steering arrows (car driver) can be switched.
    static void NotifyVehicleState(bool inVehicle, bool isDriver, bool isAircraft);

    static inline CVector2D radarPos;
    static inline CVector2D radarSize;

    static void AddChatMessage(const char msg[]);

    static void SetChatInput(const char ch[]);

    static void ToggleChatInput(bool toggle);

    static void ToggleProgressTexts(bool toggle);

    void ToggleChat(bool toggle);

    static void ChangeChatTextSize(int size);

    static void UpdateSalary(int salary, int lvl, float exp);

    static int iWantedLevel;

    static void addGiveDamageNotify(PLAYERID Id, int weaponId, float damage, ePedPieceTypes i);
    static PLAYERID lastGiveDamagePlayerId;
    static float fLastGiveDamage;

    static void addTakeDamageNotify(char *nick, int weaponId, float damage);

    static void toggleServerLogo(bool toggle);

    static void toggleGreenZone(bool toggle);

    static void toggleGps(bool toggle);

    static void updateLevelInfo(int level, int currentexp, int maxexp);

    static void showUpdateTargetNotify(int type, char *text);

    static void hideTargetNotify();
    static int iSatiety;

    static void updateBars();

    static bool NeededRenderPassengerButton();
};

