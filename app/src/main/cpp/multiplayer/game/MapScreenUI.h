// ENDLESS: modern map screen (legend panel like Grand / Black Russia) + gang zones on the map.
#pragma once

#include <cstdint>

class CRect;

namespace MapScreenUI {
    // drawn at the end of the game's Menu_MapRender (only while the map is open)
    void Render();

    // touch while the map is open; returns true when the touch belongs to the legend panel
    // (then the game must not get it, otherwise a GPS marker would be placed under the panel)
    bool OnTouch(int type, int x, int y);

    // Family War / Van War area on the full map (the game's DrawAreaOnRadar is only used for the radar)
    void DrawZoneOnMap(const CRect& worldRect, uint32_t dwColor);
}
