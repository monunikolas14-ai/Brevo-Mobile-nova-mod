//
// Created on 03.02.2023.
//

#include "WidgetGta.h"
#include "main.h"
#include "game/game.h"
#include "net/netgame.h"
#include "util/patch.h"
#include "java_systems/HUD.h"
#include "WidgetRegionLook.h"
#include "java_systems/SelectEntity.h"
#include "TouchInterface.h"
#include "WidgetButton.h"
#include "GrandWidgetSkin.h"
#include "game/Timer.h"

void CWidgetGta::SetEnabled(bool bEnabled) {
    m_bEnabled = bEnabled;
}

// ENDLESS: hide a widget by moving it off screen. The real position is remembered per widget,
// so a button can never "drift" away and stay invisible (old code checked OriginY >= 0, which broke
// buttons with a negative position and buttons that were reloaded while hidden).
static constexpr float GRX_HIDE_SHIFT = 10000.0f;
static bool  s_bWidgetHidden[WidgetIDs::NUM_WIDGETS] = { false };
static float s_fWidgetSavedY[WidgetIDs::NUM_WIDGETS] = { 0.0f };

static void setWidgetVisible(int id, bool shouldShow) {
    if (!CTouchInterface::m_pWidgets) return;
    CWidgetGta* widget = CTouchInterface::m_pWidgets[id];
    if (!widget) return;

    if (shouldShow) {
        if (s_bWidgetHidden[id]) {
            // restore only if nobody moved it meanwhile (layout reload / HUD editor)
            if (widget->m_fOriginY == s_fWidgetSavedY[id] - GRX_HIDE_SHIFT)
                widget->m_fOriginY = s_fWidgetSavedY[id];
            s_bWidgetHidden[id] = false;
        }
    } else {
        if (s_bWidgetHidden[id] && widget->m_fOriginY == s_fWidgetSavedY[id] - GRX_HIDE_SHIFT)
            return; // already hidden by us
        s_fWidgetSavedY[id] = widget->m_fOriginY;
        widget->m_fOriginY = s_fWidgetSavedY[id] - GRX_HIDE_SHIFT;
        s_bWidgetHidden[id] = true;
    }
}

bool (*CWidget__IsTouched)(uintptr_t *thiz, CVector2D *pVecOut);
bool CWidget__IsTouched_hook(uintptr_t *thiz, CVector2D *pVecOut) {
    return CWidget__IsTouched(thiz, pVecOut);
}

// ENDLESS: the on-foot stick and all vehicle steering widgets are replaced by the Java glass joystick.
void (*CWidgetButton__Update)(CWidgetButton* thiz);
void CWidgetButton__Update_hook(CWidgetButton* thiz) {
    if (CTouchInterface::m_pWidgets) {
        auto** w = CTouchInterface::m_pWidgets;
        // ENDLESS: map opens with a 1 s hold on the radar. Right after the map / pause menu is closed the
        // radar may still think it is held (the finger was lifted while the game was paused), which opened
        // the map again at once ("map stuck"). Block it for 1.5 s after resuming.
        if (w[WidgetIDs::WIDGET_RADAR])
            w[WidgetIDs::WIDGET_RADAR]->m_fTapHoldTime =
                (GetTickCount() - CTimer::m_nLastUserPauseEnd < 1500) ? 999.0f : 1.0f;
        if (w[WidgetIDs::WIDGET_PHONE]) w[WidgetIDs::WIDGET_PHONE]->m_bEnabled = false; // voice / mic: off
        if (w[WidgetIDs::WIDGET_VEHICLE_SHOOT_LEFT]) w[WidgetIDs::WIDGET_VEHICLE_SHOOT_LEFT]->m_bEnabled = false;
        if (w[WidgetIDs::WIDGET_VEHICLE_SHOOT_RIGHT]) w[WidgetIDs::WIDGET_VEHICLE_SHOOT_RIGHT]->m_bEnabled = false;
        for (int id : { (int)WidgetIDs::WIDGET_PED_MOVE, (int)WidgetIDs::WIDGET_VEHICLE_STEER_LEFT,
                        (int)WidgetIDs::WIDGET_VEHICLE_STEER_RIGHT, (int)WidgetIDs::WIDGET_VEHICLE_STEER_ANALOG }) {
            if (w[id]) w[id]->m_bEnabled = false;
            setWidgetVisible(id, false);
        }
    }

    if (pNetGame && CTouchInterface::m_pWidgets) {
        const auto pPlayerPed = CLocalPlayer::GetPlayerPed();
        if (pPlayerPed && pPlayerPed->m_pPed) {
            bool bSwimming   = pPlayerPed->m_pPed->physicalFlags.bSubmergedInWater;
            bool isInVehicle = pPlayerPed->m_pPed->IsInVehicle();
            bool isDriver    = pPlayerPed->m_pPed->IsADriver();
            // ENDLESS: driving buttons are shown for the driver even with the engine off
            bool showDrive   = !bSwimming && isInVehicle && isDriver;
            // ENDLESS: helicopters and planes are flown with the joystick (x = roll / turn, y = pitch,
            // read by CPad::GetSteeringLeftRight / GetSteeringUpDown in pad.cpp). Same vtables as CVehicleSamp::GetVehicleSubtype.
            bool isAircraft = false;
            if (isInVehicle && pPlayerPed->m_pPed->pVehicle) {
                uintptr vt = *(uintptr*)pPlayerPed->m_pPed->pVehicle;
                isAircraft = vt == g_libGTASA + (VER_x32 ? 0x0066DD84 : 0x83C968)   // CPlane
                          || vt == g_libGTASA + (VER_x32 ? 0x0066DB34 : 0x83C4C8);  // CHeli
            }
            CHUD::NotifyVehicleState(isInVehicle, isDriver, isAircraft);

            setWidgetVisible(WidgetIDs::WIDGET_PHONE, false);
            setWidgetVisible(WidgetIDs::WIDGET_BUTTON_SWIM, bSwimming);
            setWidgetVisible(WidgetIDs::WIDGET_BUTTON_DIVE, bSwimming);
            setWidgetVisible(WidgetIDs::WIDGET_SPRINT, !(bSwimming || isInVehicle));
            setWidgetVisible(WidgetIDs::WIDGET_ACCELERATE, showDrive);
            setWidgetVisible(WidgetIDs::WIDGET_BRAKE, showDrive);
            setWidgetVisible(WidgetIDs::WIDGET_HANDBRAKE, showDrive);
            setWidgetVisible(WidgetIDs::WIDGET_HORN, showDrive);

            bool bArmed = false;
            auto& ped = *pPlayerPed->m_pPed;
            int weaponType = 0;
            if (ped.m_nActiveWeaponSlot < 13)
                weaponType = (int)ped.m_aWeapons[ped.m_nActiveWeaponSlot].m_nType;
            bArmed = weaponType != 0;
            GrandWidgetSkin::iWeaponType = weaponType;
            GrandWidgetSkin::Apply(bArmed);
        }
    }

    CWidgetButton__Update(thiz);
}

// ENDLESS: long press on the screen.
// GTA: holding a finger on the camera area = look behind; lifting it = normal camera again.
// Before, the long press was always taken away for the player-actions menu, which left the camera
// half stuck. Now: long press on another player = actions menu (as before), anywhere else = look behind
// only while the finger is held.
void (*CWidgetRegionLook__Update)(CWidgetRegionLook *thiz);
void CWidgetRegionLook__Update_hook(CWidgetRegionLook *thiz) {
    CWidgetRegionLook__Update(thiz);

    if (!thiz->m_bLookBack) {
        CActionsPed::bPressed = false;
        return;
    }

    // the finger is gone: never keep looking back
    CVector2D touch;
    if (!thiz->IsTouched(&touch)) {
        thiz->m_bLookBack = false;
        CActionsPed::bPressed = false;
        return;
    }

    // a player is under the finger: open the actions menu instead of looking back
    if (CActionsPed::bPressed || (pNetGame && CActionsPed::findSelectEntity() != INVALID_PLAYER_ID)) {
        thiz->m_bLookBack = false;
        CActionsPed::bPressed = true;
        return;
    }
    CActionsPed::bPressed = false; // look behind (GTA handles the camera)
}

void (*CWidgetButtonEnterCar__Draw)(uintptr_t *thiz);
void CWidgetButtonEnterCar__Draw_hook(uintptr_t *thiz) {


    if(!CHUD::bIsShowEnterExitButt)
        return;

    CWidgetButtonEnterCar__Draw(thiz);
}

void (*CWidgetButton__Enabled)(CWidgetButton* thiz, bool bEnabled);
void CWidgetButton__Enabled_hook(CWidgetButton* thiz, bool bEnabled) {
    auto** w = CTouchInterface::m_pWidgets;
    if (w) {
        for (int id : { (int)WidgetIDs::WIDGET_PED_MOVE, (int)WidgetIDs::WIDGET_VEHICLE_STEER_LEFT,
                        (int)WidgetIDs::WIDGET_VEHICLE_STEER_RIGHT, (int)WidgetIDs::WIDGET_VEHICLE_STEER_ANALOG }) {
            if (thiz == (CWidgetButton*)w[id]) {
                CWidgetButton__Enabled(thiz, false); // replaced by the glass joystick
                return;
            }
        }
    }

    // ENDLESS: null checks (crash when the ped was not created yet / widgets not loaded)
    if (pNetGame && w) {
        const auto pPlayerPed = CLocalPlayer::GetPlayerPed();
        if (pPlayerPed && pPlayerPed->m_pPed) {
            bool bSwimming = pPlayerPed->m_pPed->physicalFlags.bSubmergedInWater;
            bool isInVehicle = pPlayerPed->m_pPed->IsInVehicle();
            bool isInDriver = pPlayerPed->m_pPed->IsADriver();

            if (thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_BUTTON_SWIM] || thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_BUTTON_DIVE])
                bEnabled = bSwimming;
            else if (thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_SPRINT])
                bEnabled = !(bSwimming || isInVehicle);
            else if (thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_ACCELERATE] || thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_BRAKE]
                  || thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_HANDBRAKE] || thiz == (CWidgetButton*)w[WidgetIDs::WIDGET_HORN])
                bEnabled = !bSwimming && isInDriver;
        }
    }

    CWidgetButton__Enabled(thiz, bEnabled);
}

// ENDLESS: "no fire button with a gun". GTA's CWidgetButtonAttack::Update puts the icon of the weapon in hand on the
// button. Those icons are not in our cache, so the button had no picture and disappeared as soon as a gun was taken.
// After GTA's update we put our glass fire / fist icon back.
void (*CWidgetButtonAttack__Update)(CWidgetGta* thiz);
void CWidgetButtonAttack__Update_hook(CWidgetGta* thiz) {
    CWidgetButtonAttack__Update(thiz);
    GrandWidgetSkin::ApplyAttack(GrandWidgetSkin::iWeaponType);
}

// ENDLESS: same for the aim (lock-on) button that appears with a gun
void (*CWidgetButtonTargeting__Update)(CWidgetGta* thiz);
void CWidgetButtonTargeting__Update_hook(CWidgetGta* thiz) {
    CWidgetButtonTargeting__Update(thiz);
    GrandWidgetSkin::ApplyTargeting();
}

void CWidgetGta::InjectHooks() {
    CHook::InlineHook("_ZN19CWidgetButtonAttack6UpdateEv", &CWidgetButtonAttack__Update_hook, &CWidgetButtonAttack__Update);
    CHook::InlineHook("_ZN22CWidgetButtonTargeting6UpdateEv", &CWidgetButtonTargeting__Update_hook, &CWidgetButtonTargeting__Update);
    CHook::InstallPLT(g_libGTASA + (VER_x32 ? 0x66486C : 0x82A150), &CWidgetRegionLook__Update_hook, &CWidgetRegionLook__Update);
    CHook::InlineHook("_ZN21CWidgetButtonEnterCar4DrawEv", &CWidgetButtonEnterCar__Draw_hook, &CWidgetButtonEnterCar__Draw);
    CHook::InlineHook("_ZN7CWidget10SetEnabledEb", &CWidgetButton__Enabled_hook, &CWidgetButton__Enabled);
    CHook::InstallPLT(g_libGTASA + (VER_x32 ? 0x00671424 : 0x842408), &CWidgetButton__Update_hook, &CWidgetButton__Update);
}

void CWidgetGta::SetTexture(const char *name) {
    m_Sprite.m_pTexture = CUtil::LoadTextureFromDB("mobile", name);
}

bool CWidgetGta::IsReleased(CVector2D *pVecOut) {
    return CHook::CallFunction<bool>(g_libGTASA + (VER_x32 ? 0x002B3484 + 1 : 0x372794), this, pVecOut);
}

bool CWidgetGta::IsTouched(CVector2D *pVecOut) {
    return CHook::CallFunction<bool>(g_libGTASA + (VER_x32 ? 0x002B3324 + 1 : 0x3725D0), this, pVecOut);
}


