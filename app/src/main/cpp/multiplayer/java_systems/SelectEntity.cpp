//
// Created on 01.05.2023.
//
#include "game/Core/Vector.h"
#include "net/netgame.h"
#include "game/Render/Sprite.h"
#include "../game/Widgets/TouchInterface.h"
#include "game/util.h"
#include "gui/gui.h"
#include "SelectEntity.h"
#include "net/VehiclePool.h"
#include "net/localplayer.h"
#include "util/CJavaWrapper.h"
#include "../game/Entity/Ped/Ped.h"
#include "util/patch.h"
#include "game/Widgets/WidgetGta.h"

uint16_t CActionsPed::findSelectEntity() {
    if (!pNetGame) return INVALID_PLAYER_ID;

    CVector vecOut;

    m_nSelectedId = INVALID_PLAYER_ID;
    m_nTargetType = 0;
    m_nTargetId   = 0xFFFF;

    const RwV2d touch { (RwReal) CTouchInterface::lastPosX, (RwReal) CTouchInterface::lastPosY };
    float minDist = 1000.f;

    // players (5 m around, finger within 150 px of the ped)
    for (auto & pair: CPlayerPool::spawnedPlayers) {
        auto pPlayer = pair.second;
        // ENDLESS: null checks (player streamed out / ped not created yet)
        if(!pPlayer || !pPlayer->GetPlayerPed() || !pPlayer->GetPlayerPed()->m_pPed) continue;

        if(pPlayer->GetPlayerPed()->m_pPed->GetDistanceFromLocalPlayerPed() > 5)
            continue;

        CVector vec = pPlayer->GetPlayerPed()->m_pPed->GetPosition();
        if(!CSprite::CalcScreenCoors(vec, &vecOut, nullptr, nullptr, false, false)) continue;

        float dist = abs(CUtil::GetDistanceBetween2DPoints(touch, {vecOut.x, vecOut.y}));
        if(minDist > dist && dist < 150) {
            minDist = dist;
            m_nSelectedId = pPlayer->GetID();
        }
    }
    if(m_nSelectedId != INVALID_PLAYER_ID) {
        m_nTargetType = 1;
        m_nTargetId = m_nSelectedId;
        return m_nSelectedId;
    }

    // ENDLESS: vehicles (6 m around, finger within 260 px of the car body centre)
    auto pLocal = CLocalPlayer::GetPlayerPed();
    if(pLocal && pLocal->m_pPed && pLocal->m_pPed->IsInVehicle()) return INVALID_PLAYER_ID;

    minDist = 1000.f;
    for (auto & pair : CVehiclePool::list) {
        auto pVeh = pair.second;
        if(!pVeh || !pVeh->m_pVehicle) continue;
        if(pVeh->m_pVehicle->GetDistanceFromLocalPlayerPed() > 6.0f) continue;

        CVector vec = pVeh->m_pVehicle->GetPosition();
        if(!CSprite::CalcScreenCoors(vec, &vecOut, nullptr, nullptr, false, false)) continue;

        float dist = abs(CUtil::GetDistanceBetween2DPoints(touch, {vecOut.x, vecOut.y}));
        if(minDist > dist && dist < 260) {
            minDist = dist;
            m_nTargetType = 2;
            m_nTargetId = (uint16_t) pair.first;
        }
    }
    return m_nTargetType == 2 ? VEHICLE_TARGET : INVALID_PLAYER_ID;
}

void CActionsPed::drawProgress()
{
    // ENDLESS: one request per long press (wait until the finger is lifted)
    static bool s_bFired = false;
    if(!bPressed) { s_bFired = false; m_dwProgress = 0; return; }
    if(s_bFired) return;

    if(m_dwProgress == 0) {
        if (findSelectEntity() != INVALID_PLAYER_ID)
            m_dwProgress ++;
        return;
    }
    m_dwProgress++;
    CGUI::CreateCircleProgressBar(
            ImVec2(CTouchInterface::lastPosX, CTouchInterface::lastPosY - 300),
            0xffffffff, // ENDLESS: white
            m_dwProgress,
            60,
            18
    );
    if(m_dwProgress >= 100) {
        s_bFired = true;
        showActions();
    }
}

// ENDLESS: the long press finished -> ask the server for the "Available actions" menu
// (packet 254, ui 109, action 1, "p|<playerid>" or "v|<vehicleid>"). The server checks distance and
// faction / ownership and opens the glass InteractionMenu.
void CActionsPed::sendInteractRequest() {
    if(!pNetGame || m_nTargetType == 0 || m_nTargetId == 0xFFFF) return;

    char data[16];
    snprintf(data, sizeof(data), "%c|%u", m_nTargetType == 1 ? 'p' : 'v', (unsigned) m_nTargetId);
    std::string sendData(data);

    RakNet::BitStream bs;
    bs.Write((uint8_t)  PACKET_ANDROID_GUI);
    bs.Write((uint32_t) 109);
    bs.Write((uint32_t) 1);
    bs.Write(sendData);
    pNetGame->GetRakClient()->Send(&bs, HIGH_PRIORITY, RELIABLE_ORDERED, 0);
}

void CActionsPed::showActions() {
    sendInteractRequest();
    m_dwProgress = 0;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_gui_ActionsPed_nativeDelCppObject(JNIEnv *env, jobject thiz) {
    CActionsPed::DeleteCppObject();
}