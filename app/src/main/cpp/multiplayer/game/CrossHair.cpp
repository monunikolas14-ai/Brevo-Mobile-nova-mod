//
// Created on 10.11.2023.
//

#include "CrossHair.h"
#include "common.h"
#include "../util/util.h"
#include "../main.h"
#include "../util/patch.h"
#include "../net/netgame.h"
#include "game.h"
#include "Entity/Ped/PlayerPed.h"

void CCrossHair::Init()
{
    // ENDLESS FIX (crash when aiming a weapon): Init() was never called (commented out in game.cpp), so
    // pCircleTex / pSniperTex stayed nullptr and Render() crashed in CSprite2d::Draw (fault address 0x0).
    // Now Render() calls Init() itself, once, and nothing is drawn while a texture is missing.
    if (m_bInitDone) return;
    m_bInitDone = true;
    Log("CCrossHair::Init");
    pCircleTex = new CSprite2d();
    pCircleTex->m_pTexture = CUtil::LoadTextureFromDB("txd", "siteM16", false);
    pSniperTex = new CSprite2d();
    pSniperTex->m_pTexture = CUtil::LoadTextureFromDB("txd", "sniperCross", false);
    if (!pCircleTex->m_pTexture) Log("CCrossHair: siteM16 not found in texdb 'txd' - circle crosshair disabled");
    if (!pSniperTex->m_pTexture) Log("CCrossHair: sniperCross not found in texdb 'txd' - sniper crosshair disabled");
}

bool CCrossHair::IsCircleCrosshairMode(eCamMode mode)
{
    return mode == MODE_AIMWEAPON ||
           mode == MODE_DW_CAM_MAN ||
           (mode & 0xFFFD) == MODE_AIMWEAPON_ATTACHED;
}

bool CCrossHair::IsSniperCrosshairMode(eCamMode mode)
{
    return mode == MODE_SNIPER || mode == MODE_ROCKETLAUNCHER_HS;
}

void CCrossHair::Render()
{
    if (!m_bInitDone)
        Init();

    m_UsedCrossHair = false;
    const auto pPed = GamePool_FindPlayerPed();
    if (!pPed)
        return;

    const auto camMode = static_cast<eCamMode>(GameGetLocalPlayerCameraMode());
    if (IsCircleCrosshairMode(camMode))
    {
        if (!pCircleTex || !pCircleTex->m_pTexture)
            return;
        static float fCHairScreenMultX = (RsGlobal->maximumWidth - (RsGlobal->maximumHeight / 9 * 16)) / 2 + ((RsGlobal->maximumHeight / 9 * 16) * 0.524);
        static float fFixedOffset = RsGlobal->maximumWidth / (RsGlobal->maximumWidth - (RsGlobal->maximumHeight / 9 * 16)) * 2.0;
        const auto gunRadius = reinterpret_cast<CPlayerPed*>(pPed)->GetWeaponRadiusOnScreen();
        static float fCHairScreenMultY = (RsGlobal->maximumHeight / 9 * 16) / 10 * 6 * 0.4 + fFixedOffset;

        RwRenderStateSet(rwRENDERSTATETEXTUREFILTER, RWRSTATE(rwFILTERLINEAR));
        RwRenderStateSet(rwRENDERSTATEZWRITEENABLE, RWRSTATE(FALSE));

        float f1 = ((RsGlobal->maximumHeight / 448.0) * 64.0) * gunRadius;

        float fPosX1 = ((f1 * 0.5) + fCHairScreenMultX) - f1;
        float fPosY1 = ((f1 * 0.5) + fCHairScreenMultY) - f1;

        float fPosX2 = (f1 * 0.5) + fPosX1;
        float fPosY2 = (f1 * 0.5) + fPosY1;

        pCircleTex->Draw(CRect{fPosX1, fPosY1, fPosX2, fPosY2}, CRGBA(255, 255, 255, 255));
        pCircleTex->Draw(CRect{fPosX1 + f1, fPosY1, fPosX2, fPosY2}, CRGBA(255, 255, 255, 255));
        pCircleTex->Draw(CRect{fPosX1, fPosY1 + f1, fPosX2, fPosY2}, CRGBA(255, 255, 255, 255));
        pCircleTex->Draw(CRect{fPosX1 + f1, fPosY1 + f1, fPosX2, fPosY2}, CRGBA(255, 255, 255, 255));
        m_UsedCrossHair = false;
        return;
    }
    else if (IsSniperCrosshairMode(camMode))
    {
        m_UsedCrossHair = true; // scope view: attached objects of the local player stay hidden (PedSamp.cpp)
        if (!pSniperTex || !pSniperTex->m_pTexture)
            return;
        CRGBA white {255, 255, 255, 255};
        pSniperTex->Draw(0.0f, 0.0f, RsGlobal->maximumWidth, RsGlobal->maximumHeight, &white);
        return;
    }
    m_UsedCrossHair = false;
}