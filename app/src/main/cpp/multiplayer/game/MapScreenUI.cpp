// ENDLESS: modern map screen.
//  - "Legend" panel in the top-right corner (like Grand / Black Russia): dark header with a chevron,
//    tap = open / close, the list shows only the icon types that are on the map right now, drag = scroll.
//  - Touches on the panel are not passed to the game (no GPS marker is placed under the panel).
//  - Gang zones (Family War / Van War) on the full map, placed exactly like the blips.
// Everything is drawn with the game's own CSprite2d / CFont, right after Menu_MapRender.

#include "../main.h"
#include "game.h"
#include "font.h"
#include "sprite2d.h"
#include "Radar.h"
#include "Core/Rect.h"
#include "Mobile/MobileMenu/MobileMenu.h"
#include "../gui/gui.h"
#include "MapScreenUI.h"

#include <algorithm>
#include <vector>
#include <cmath>
#include <cstring>

extern bool gMapStyleBypass;   // defined (global scope) in Mobile/MobileMenu/MobileMenu.cpp

namespace {

// ---------------------------------------------------------------- legend names
// Names follow the server (force.pwn map icons); other ids keep the usual San Andreas meaning.
const char* IconName(int id)
{
    switch (id) {
        case 31: return "Vacant House";
        case 32: return "Acquired House";
        case 52: return "Shop 24/7";
        case 55: return "Car Dealership";
        case 27: return "Car Service";
        case 19: return "City Hall";
        case 12: return "Bank";
        case 30: return "Police / FSB";
        case 22: return "Hospital";
        case 23: return "TV and Radio Company";
        case 59: return "Military Unit";
        case 25: return "Casino";
        case 34: return "Realtor";
        case 40: return "Apartments";
        case 49: return "Bar";
        case 5:  return "Airport";
        case 6:  return "Gun Shop";
        case 7:  return "Barber";
        case 9:  return "Boatyard";
        case 10: return "Burger Shot";
        case 11: return "Construction";
        case 14: return "Cluckin' Bell";
        case 16: return "Accident";
        case 17: return "Diner";
        case 18: return "Weapons";
        case 20: return "Fire Station";
        case 24: return "Studio";
        case 26: return "Club";
        case 29: return "Pizza";
        case 33: return "Race";
        case 35: return "Save Point";
        case 36: return "Driving School";
        case 37: return "Information";
        case 39: return "Tattoo";
        case 41: return "Waypoint";
        case 42: return "Ranch";
        case 44: return "Casino";
        case 45: return "Clothes Shop";
        case 47: return "Electronics";
        case 48: return "Night Club";
        case 50: return "Restaurant";
        case 51: return "Trucking";
        case 53: return "Race";
        case 54: return "Gym";
        case 56: return "Lighthouse";
        case 57: return "Airstrip";
        case 58: case 60: case 61: case 62: return "Gang Territory";
        case 63: return "Paint Shop";
        default: return "Point of Interest";
    }
}

// houses first (like the screenshot), the rest in the order they were found
int IconOrder(int id) { return id == 31 ? 0 : id == 32 ? 1 : 2; }

// ---------------------------------------------------------------- state
bool  gOpen        = true;   // list visible
int   gScroll      = 0;      // first visible row
int   gRows        = 0;      // rows in the list (last frame)
int   gVisibleRows = 0;

// panel rectangles in screen pixels (last frame), used by OnTouch
float hdrL = -1, hdrT = -1, hdrR = -1, hdrB = -1;   // nothing is hit before the first frame
float lstL = -1, lstT = -1, lstR = -1, lstB = -1;
float gRowH = 1.0f;

// touch capture
bool  gCaptured   = false;
bool  gDragged    = false;
bool  gOnHeader   = false;
float gTouchY0    = 0.0f;
int   gScroll0    = 0;

bool Inside(float x, float y, float l, float t, float r, float b) { return x >= l && x <= r && y >= t && y <= b; }

void Box(float l, float t, float r, float b, CRGBA c)
{
    CSprite2d::DrawRect(CRect{l, t, r, b}, c);
}

void Text(float x, float y, float h, const char* s, CRGBA c)
{
    // same scaling as SA-MP textdraws (textdraw.cpp): h = letter height in 640x448 units
    const float W = (float)RsGlobal->maximumWidth, H = (float)RsGlobal->maximumHeight;
    CFont::SetScale(W / 640.0f * h * 0.24f, H / 448.0f * h * 0.5f);
    CFont::SetColor((uint32_t*)&c);
    CFont::SetJustify(0);
    CFont::SetOrientation(1);                 // left
    CFont::SetWrapX(W * 2.0f);
    CFont::SetBackground(0, 0);
    CFont::SetProportional(1);
    CFont::SetEdge(0);
    CFont::SetDropShadowPosition(0);
    CFont::SetFontStyle(1);
    CFont::PrintString(x, y, s);
}

// chevron (^ when open, v when closed) made of small squares
void Chevron(float cx, float cy, float size, bool up, CRGBA c)
{
    const float d = size * 0.16f;
    for (int row = 0; row < 2; ++row) {
        const float oy = (row == 0 ? -size * 0.22f : size * 0.22f);
        for (int i = -3; i <= 3; ++i) {
            const float px = cx + i * d;
            const float py = cy + oy + (up ? std::fabs((float)i) * d : -std::fabs((float)i) * d);
            Box(px - d * 0.6f, py - d * 0.6f, px + d * 0.6f, py + d * 0.6f, c);
        }
    }
}

} // namespace

// =====================================================================================================
void MapScreenUI::Render()
{
    if (!gMobileMenu || !gMobileMenu->DisplayingMap) return;

    const float W = (float)RsGlobal->maximumWidth, H = (float)RsGlobal->maximumHeight;

    // ----- which icon types are on the map now
    struct Row { int id; int order; };
    std::vector<Row> rows;
    bool seen[CRadar::MAX_RADAR_SPRITES] = {};
    for (const auto& t : CRadar::ms_RadarTrace) {
        if (!t.m_bTrackingBlip || !t.HasSprite()) continue;
        const int id = (int)t.m_nBlipSprite;
        if (id <= 4 || id >= (int)CRadar::MAX_RADAR_SPRITES || seen[id]) continue;  // 1-4 = player / north / centre
        if (!CRadar::RadarBlipSprites[id].m_pTexture) continue;
        seen[id] = true;
        rows.push_back({id, IconOrder(id)});
    }
    std::stable_sort(rows.begin(), rows.end(), [](const Row& a, const Row& b) { return a.order < b.order; });
    gRows = (int)rows.size();

    // ----- layout (pixels, based on the screen height so it looks the same on every phone)
    const float pad    = H * 0.018f;
    const float panelW = std::min(W * 0.30f, H * 0.80f);
    hdrR = W - H * 0.06f;
    hdrL = hdrR - panelW;
    hdrT = H * 0.04f;
    hdrB = hdrT + H * 0.095f;

    gRowH = H * 0.0625f;
    lstL = hdrL; lstR = hdrR;
    lstT = hdrB + H * 0.012f;
    const float maxListH = H * 0.92f - lstT;
    gVisibleRows = std::max(1, (int)(maxListH / gRowH));
    const int shown = std::min(gVisibleRows, gRows);
    lstB = lstT + shown * gRowH + pad;

    gScroll = std::clamp(gScroll, 0, std::max(0, gRows - gVisibleRows));

    // ENDLESS PURPLE THEME
    const CRGBA panel(24, 14, 42, 235);
    const CRGBA accent(168, 85, 247, 255);
    const CRGBA white(255, 255, 255, 255);
    const CRGBA grey(201, 182, 255, 255);

    // ----- header (violet strip on the left edge)
    Box(hdrL, hdrT, hdrR, hdrB, panel);
    Box(hdrL, hdrT, hdrL + pad * 0.35f, hdrB, accent);
    Text(hdrL + pad * 1.4f, hdrT + (hdrB - hdrT) * 0.30f, 1.05f, "Legend", grey);
    Chevron(hdrR - pad * 3.0f, (hdrT + hdrB) * 0.5f, (hdrB - hdrT) * 0.55f, gOpen, white);

    // ----- list
    if (gOpen && gRows > 0) {
        Box(lstL, lstT, lstR, lstB, panel);

        const float icon = gRowH * 0.62f;
        for (int i = 0; i < shown; ++i) {
            const int r = gScroll + i;
            if (r >= gRows) break;
            const float y0 = lstT + pad * 0.5f + i * gRowH;
            const float cy = y0 + gRowH * 0.5f;
            const float ix = lstL + pad * 1.2f;
            CRadar::RadarBlipSprites[rows[r].id].Draw(CRect{ix, cy - icon * 0.5f, ix + icon, cy + icon * 0.5f}, white);
            Text(ix + icon + pad, cy - gRowH * 0.30f, 1.15f, IconName(rows[r].id), white);
        }

        // scroll bar when the list is longer than the panel
        if (gRows > gVisibleRows) {
            const float trackT = lstT + pad * 0.5f, trackB = lstB - pad * 0.5f;
            const float barH = (trackB - trackT) * (float)gVisibleRows / (float)gRows;
            const float barT = trackT + (trackB - trackT - barH) * (float)gScroll / (float)(gRows - gVisibleRows);
            Box(lstR - pad * 0.55f, barT, lstR - pad * 0.25f, barT + barH, CRGBA(168, 85, 247, 200));
        }
    }
}

// =====================================================================================================
bool MapScreenUI::OnTouch(int type, int x, int y)
{
    if (!gMobileMenu || !gMobileMenu->DisplayingMap) { gCaptured = false; return false; }

    const float fx = (float)x, fy = (float)y;
    const bool onHeader = Inside(fx, fy, hdrL, hdrT, hdrR, hdrB);
    const bool onList   = gOpen && gRows > 0 && Inside(fx, fy, lstL, lstT, lstR, lstB);

    switch (type) {
        case TOUCH_PUSH:
            if (!onHeader && !onList) return false;
            gCaptured = true;
            gDragged  = false;
            gOnHeader = onHeader;
            gTouchY0  = fy;
            gScroll0  = gScroll;
            return true;

        case TOUCH_MOVE:
            if (!gCaptured) return false;
            if (!gOnHeader && gRowH > 0.0f) {
                const float dy = fy - gTouchY0;
                if (std::fabs(dy) > gRowH * 0.3f) gDragged = true;
                gScroll = std::clamp(gScroll0 - (int)std::lround(dy / gRowH), 0, std::max(0, gRows - gVisibleRows));
            }
            return true;

        case TOUCH_POP:
            if (!gCaptured) return false;
            gCaptured = false;
            if (gOnHeader && onHeader && !gDragged) { gOpen = !gOpen; gScroll = 0; }
            return true;

        default:
            return gCaptured;
    }
}

// =====================================================================================================
// world rect -> map screen, the same way the blips are placed (Radar.cpp: GetRadarAndScreenPos + Limit)
static void WorldToMapScreen(float wx, float wy, float& sx, float& sy)
{
    CVector2D r;
    r.x = (wx - CRadar::vec2DRadarOrigin.x) / CRadar::m_radarRange;
    r.y = (wy - CRadar::vec2DRadarOrigin.y) / CRadar::m_radarRange;
    const float c = CRadar::getCachedCos(), s = CRadar::getCachedSin();
    const float rx = c * r.x + s * r.y;
    const float ry = c * r.y - s * r.x;
    sx = SCREEN_STRETCH_Y(gMobileMenu->MAP_OFFSET_X + rx * gMobileMenu->NEW_MAP_SCALE);
    sy = SCREEN_STRETCH_Y(gMobileMenu->MAP_OFFSET_Y - ry * gMobileMenu->NEW_MAP_SCALE);
    CRadar::LimitToMap(sx, sy);
}

void MapScreenUI::DrawZoneOnMap(const CRect& w, uint32_t dwColor)
{
    if (!gMobileMenu || CRadar::m_radarRange <= 0.0f) return;

    // CRect{minX, minY, maxX, maxY} -> left = minX, bottom = minY, right = maxX, top = maxY
    float xs[4], ys[4];
    WorldToMapScreen(w.left,  w.bottom, xs[0], ys[0]);
    WorldToMapScreen(w.right, w.bottom, xs[1], ys[1]);
    WorldToMapScreen(w.right, w.top,    xs[2], ys[2]);
    WorldToMapScreen(w.left,  w.top,    xs[3], ys[3]);

    const float l = *std::min_element(xs, xs + 4), r = *std::max_element(xs, xs + 4);
    const float t = *std::min_element(ys, ys + 4), b = *std::max_element(ys, ys + 4);
    if (r - l < 1.0f || b - t < 1.0f) return;               // completely outside the visible map

    CRGBA col;
    std::memcpy(&col, &dwColor, 4);                          // same byte order the game's DrawAreaOnRadar uses
    if (col.a < 0x60) col.a = 0x60;                          // stays visible on the bright map tiles
    if (col.a > 0x99) col.a = 0x99;                          // ENDLESS: never hide the map under the zone
    gMapStyleBypass = true;
    CSprite2d::DrawRect(CRect{l, t, r, b}, col);
    gMapStyleBypass = false;
}
