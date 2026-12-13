#include "../main.h"
#include "../game/game.h"
#include "netgame.h"
#include <cmath>
#include <mutex>
#include "../game/MapScreenUI.h"

extern bool bFullMap; // Radar.cpp: true while the game draws the gang overlay of the full map

// ENDLESS: gang zones (Family War / Van War red area on the radar and the map).
//  - every access is locked (RPCs and the radar drawing must never touch the list at the same time)
//  - broken coordinates (NaN / inf / swapped min-max / outside the world) are fixed or ignored
//  - at most 1024 zones, zones with alpha 0 are not drawn
static std::recursive_mutex g_GangZoneMutex;
static constexpr float kWorldLimit = 20000.0f;

static bool GZ_Valid(float v) { return std::isfinite(v) && v > -kWorldLimit && v < kWorldLimit; }

void CGangZonePool::Free()
{
    std::lock_guard<std::recursive_mutex> lock(g_GangZoneMutex);
    for (auto& pair : list) delete pair.second;
    list.clear();
}

void CGangZonePool::New(uint16_t zoneId, float fMinX, float fMinY, float fMaxX, float fMaxY, uint32_t dwColor)
{
    if (!GZ_Valid(fMinX) || !GZ_Valid(fMinY) || !GZ_Valid(fMaxX) || !GZ_Valid(fMaxY)) {
        Log("GangZone %u ignored: bad coordinates", zoneId);
        return;
    }
    if (fMinX > fMaxX) std::swap(fMinX, fMaxX);
    if (fMinY > fMaxY) std::swap(fMinY, fMaxY);

    std::lock_guard<std::recursive_mutex> lock(g_GangZoneMutex);
    Delete(zoneId);
    if (list.size() >= 1024) return;

    auto pGangZone = new GANG_ZONE;
    pGangZone->rect = {fMinX, fMinY, fMaxX, fMaxY};
    pGangZone->dwColor = dwColor;
    pGangZone->dwAltColor = dwColor;
    list[zoneId] = pGangZone;
}

void CGangZonePool::Delete(uint16_t zoneId)
{
    std::lock_guard<std::recursive_mutex> lock(g_GangZoneMutex);
    auto it = list.find(zoneId);
    if (it != list.end()) {
        delete it->second;
        list.erase(it);
    }
}

void CGangZonePool::Draw()
{
    static uint32_t dwLastTick = 0;
    static uint8_t alt = 0;
    uint32_t dwTick = GetTickCount();
    if (dwTick - dwLastTick >= 500) {
        alt = ~alt;
        dwLastTick = dwTick;
    }

    std::lock_guard<std::recursive_mutex> lock(g_GangZoneMutex);
    if (!pNetGame || list.empty()) return;
    for (auto& pair : list) {
        auto pZone = pair.second;
        if (!pZone) continue;
        uint32_t col = alt ? pZone->dwAltColor : pZone->dwColor;
        if ((col >> 24) == 0) continue;   // ABGR: fully transparent
        // ENDLESS FIX (Family War area missing on the map): on the full map the zone is drawn by the launcher,
        // placed exactly like the blips; the game's DrawAreaOnRadar is only used for the radar.
        if (bFullMap) MapScreenUI::DrawZoneOnMap(pZone->rect, col);
        else          CGame::DrawGangZone(&pZone->rect, col);
    }
}

void CGangZonePool::Flash(uint16_t zoneId, uint32_t dwColor)
{
    std::lock_guard<std::recursive_mutex> lock(g_GangZoneMutex);
    auto pZone = GetAt(zoneId);
    if (pZone) pZone->dwAltColor = dwColor;
}

void CGangZonePool::StopFlash(uint16_t zoneId)
{
    std::lock_guard<std::recursive_mutex> lock(g_GangZoneMutex);
    auto pZone = GetAt(zoneId);
    if (pZone) pZone->dwAltColor = pZone->dwColor;
}
