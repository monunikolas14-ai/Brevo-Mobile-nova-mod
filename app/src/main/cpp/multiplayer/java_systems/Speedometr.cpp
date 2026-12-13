//
// Created on 11.02.2023.
//

#include "Speedometr.h"
#include "main.h"

#include "../game/game.h"
#include "net/netgame.h"
#include "util/CJavaWrapper.h"
#include "../game/Entity/Ped/Ped.h"
#include "net/netgame.h"
#include "../game/game.h"

void CSpeedometr::UpdateSpeed()
{
    if(!CSpeedometr::clazz) return; // Java class not in this build

    if( CSpeedometr::thiz == nullptr )
        return;

    JNIEnv* env = g_pJavaWrapper->GetEnv();

    if(!env) return;
    CPedSamp *pPed = CLocalPlayer::GetPlayerPed();
    if(!pPed || !pPed->m_pPed) return;
    if(!pPed->m_pPed->IsInVehicle()) return;

    CVehicleSamp* pVehicle = pPed->GetCurrentVehicle();
    if(!pVehicle || !pVehicle->m_pVehicle) return; // ENDLESS: vehicle not in the SA-MP pool -> was a crash

    auto vecSpeed = pVehicle->m_pVehicle->GetMoveSpeed();
    auto speed = std::sqrt(vecSpeed.x * vecSpeed.x + vecSpeed.y * vecSpeed.y + vecSpeed.z * vecSpeed.z) * 179.1f;

    auto method = env->GetMethodID(clazz, "updateSpeed", "(I)V");
    env->CallVoidMethod(CSpeedometr::thiz,method, (int) speed);
}

void CSpeedometr::UpdateInfo()
{
    if(!CSpeedometr::clazz) return; // Java class not in this build

    if( CSpeedometr::thiz == nullptr ) return;

    JNIEnv* env = g_pJavaWrapper->GetEnv();

    if(!env) return;
    CPedSamp *pPed = CLocalPlayer::GetPlayerPed();
    if(!pPed || !pPed->m_pPed) return;

    if(!pPed->m_pPed->IsInVehicle()) return;

    CVehicleSamp* pVehicle = pPed->GetCurrentVehicle();
    if(!pVehicle || !pVehicle->m_pVehicle) return; // ENDLESS: was a crash

    auto method = env->GetMethodID(clazz, "updateInfo", "(IIIIIII)V");

    env->CallVoidMethod(CSpeedometr::thiz,method,
            (int) CSpeedometr::fFuel,
            (int) pVehicle->GetHealth(),
            CSpeedometr::iMilliage,
            pVehicle->m_pVehicle->m_nVehicleFlags.bEngineOn,
            (int) pVehicle->m_pVehicle->GetLightsStatus(),
            (int) pVehicle->m_pVehicle->m_nDoorLock == CARLOCK_LOCKED,
            pVehicle->m_iTurnState
    );
}



static void ToggleTurnState(eTurnState state)
{
    CPedSamp *pPlayerPed = CLocalPlayer::m_pPlayerPed;
    if(!pPlayerPed || !pPlayerPed->m_pPed || !pPlayerPed->m_pPed->IsInVehicle()) return;
    CVehicleSamp* pVehicle = pPlayerPed->GetCurrentVehicle();
    if(!pVehicle) return;

    if(pVehicle->m_iTurnState == state)
        pVehicle->m_iTurnState = eTurnState::TURN_OFF;
    else
        pVehicle->m_iTurnState = state;
}

// ENDLESS: Grand style car HUD buttons. Runs on the game thread (it was called from the UI thread).
// Commands match the gamemode: /engine, /light, /lk, /fm  (the old "/e" does not exist on the server)
extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_gui_Speedometer_sendClick(JNIEnv *env, jobject thiz, jint click_id) {
    int id = click_id;
    CGame::PostToMainThread([id]{
        if(!pNetGame) return;
        switch(id)
        {
            case CSpeedometr::BUTTON_ENGINE:    pNetGame->SendChatCommand("/engine"); break;
            case CSpeedometr::BUTTON_LIGHT:     pNetGame->SendChatCommand("/light");  break;
            case CSpeedometr::BUTTON_LOCK:      pNetGame->SendChatCommand("/lk");     break;
            case CSpeedometr::BUTTON_FM:        pNetGame->SendChatCommand("/fm");     break;
            case 7:                             pNetGame->SendChatCommand("/window"); break;
            case 8:                             pNetGame->SendChatCommand("/mask");   break;
            case CSpeedometr::BUTTON_TURN_LEFT: ToggleTurnState(eTurnState::TURN_LEFT);  break;
            case CSpeedometr::BUTTON_TURN_RIGHT:ToggleTurnState(eTurnState::TURN_RIGHT); break;
            case CSpeedometr::BUTTON_TURN_ALL:  ToggleTurnState(eTurnState::TURN_ALL);   break;
        }
    });
}
