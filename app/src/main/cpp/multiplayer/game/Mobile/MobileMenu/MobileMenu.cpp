//
// Created by traw-GG on 05.08.2025.
//

#include <jni.h>
#include "MobileMenu.h"
#include "util/patch.h"
#include "game/game.h"
#include "game/Widgets/TouchInterface.h"
#include "net/netgame.h"
#include "game/Radar.h"
#include "game/Entity/Ped/Ped.h"
#include "Mobile/MobileSettings/MobileSettings.h"
#include "game/MapScreenUI.h"

CMobileMenu* gMobileMenu;

void (*InitForPause)(uintptr* thiz);
void InitForPause_hook(uintptr* thiz)
{
    InitForPause(thiz);
}


// =====================================================================================================
// ENDLESS: modern map screen (pause menu map).
// libGTASA draws the map in Menu_MapRender() with the old San Andreas frontend palette: grey background
// (160,160,160), blue-grey sea around the map (111,137,170), grey frame gradients and the light-blue
// SA text colour (172,203,241). That is the "old SA-MP" look.
// While Menu_MapRender runs, the rect and text colours are switched to the dark theme of the HUD.
// Map tiles, blips, GPS route, gang zones and touch handling are untouched (all still the game's code).
// Outside the map screen the hooks only check one flag.
// =====================================================================================================
static bool gInMapRender = false;
bool gMapStyleBypass = false;   // ENDLESS: set while the launcher draws its own rects inside Menu_MapRender (gang zones)

namespace MapStyle {
    // dark theme (same family as the glass HUD)
    // ENDLESS PURPLE THEME
    constexpr uint8_t BG_R = 14,  BG_G = 8,   BG_B = 26;   // screen background (deep violet)
    constexpr uint8_t SEA_R = 26, SEA_G = 16, SEA_B = 48;  // sea outside the map tiles (violet navy)

    // ENDLESS FIX (map fully dark): the old rule "any other colour -> 85 % towards black" also hit every
    // translucent rect the game draws OVER the map tiles (and the red Family War zone), so the whole map
    // turned dark. Now only the two exact frontend colours are changed: the grey screen background and the
    // blue-grey sea around the map. Everything drawn over the map keeps its real colour.
    static inline void Restyle(uint8_t* c) {
        const uint8_t r = c[0], g = c[1], b = c[2];
        if (r == 111 && g == 137 && b == 170) { c[0] = SEA_R; c[1] = SEA_G; c[2] = SEA_B; return; }
        if (r == 160 && g == 160 && b == 160) { c[0] = BG_R;  c[1] = BG_G;  c[2] = BG_B;  return; }
    }
}

void (*Menu_MapRender)();
void Menu_MapRender_hook()
{
    gInMapRender = true;
    Menu_MapRender();
    gInMapRender = false;
    MapScreenUI::Render();          // ENDLESS: legend panel on top of the map
}

void (*Sprite2d_DrawRect)(const void* rect, const uint8_t* col);
void Sprite2d_DrawRect_hook(const void* rect, const uint8_t* col)
{
    if (!gInMapRender || gMapStyleBypass || !col) return Sprite2d_DrawRect(rect, col);
    uint8_t c[4] = {col[0], col[1], col[2], col[3]};
    MapStyle::Restyle(c);
    Sprite2d_DrawRect(rect, c);
}

void (*Sprite2d_DrawRect4)(const void* rect, const uint8_t* c1, const uint8_t* c2, const uint8_t* c3, const uint8_t* c4);
void Sprite2d_DrawRect4_hook(const void* rect, const uint8_t* c1, const uint8_t* c2, const uint8_t* c3, const uint8_t* c4)
{
    if (!gInMapRender || gMapStyleBypass || !c1 || !c2 || !c3 || !c4) return Sprite2d_DrawRect4(rect, c1, c2, c3, c4);
    uint8_t a[4] = {c1[0], c1[1], c1[2], c1[3]}, b[4] = {c2[0], c2[1], c2[2], c2[3]};
    uint8_t c[4] = {c3[0], c3[1], c3[2], c3[3]}, d[4] = {c4[0], c4[1], c4[2], c4[3]};
    MapStyle::Restyle(a); MapStyle::Restyle(b); MapStyle::Restyle(c); MapStyle::Restyle(d);
    Sprite2d_DrawRect4(rect, a, b, c, d);
}

// CFont::SetColor(CRGBA) - in libGTASA the colour is passed BY POINTER (the function starts with ldrb w9,[x0]),
// the same way textdraw.cpp calls it. Bytes in memory: r, g, b, a.
void (*Font_SetColor)(const uint8_t* col);
void Font_SetColor_hook(const uint8_t* col)
{
    if (gInMapRender && col && col[0] == 172 && col[1] == 203 && col[2] == 241) {   // old SA light-blue -> white
        uint8_t c[4] = {255, 255, 255, col[3]};
        return Font_SetColor(c);
    }
    Font_SetColor(col);
}

void CMobileMenu::InjectHooks() {
    gMobileMenu = (CMobileMenu*)(g_libGTASA + (VER_x32 ? 0x006E0074 : 0x8BE780));

    CHook::InlineHook("_ZN10MobileMenu12InitForPauseEv", &InitForPause_hook, &InitForPause);

    // ENDLESS: modern map screen (see above). All four symbols exist in the 32- and 64-bit libGTASA.so.
    CHook::InlineHook("_Z14Menu_MapRenderv", &Menu_MapRender_hook, &Menu_MapRender);
    CHook::InlineHook("_ZN9CSprite2d8DrawRectERK5CRectRK5CRGBA", &Sprite2d_DrawRect_hook, &Sprite2d_DrawRect);
    CHook::InlineHook("_ZN9CSprite2d8DrawRectERK5CRectRK5CRGBAS5_S5_S5_", &Sprite2d_DrawRect4_hook, &Sprite2d_DrawRect4);
    CHook::InlineHook("_ZN5CFont8SetColorE5CRGBA", &Font_SetColor_hook, &Font_SetColor);
}