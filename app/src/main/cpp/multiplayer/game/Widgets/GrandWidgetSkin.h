//
// ENDLESS MOBILE: Grand Mobile style glass skin for the native GTA touch buttons.
//
#pragma once

#include <cstdint>

struct RwTexture;

class GrandWidgetSkin {
public:
    // texture of one of the generated glass buttons (GRX_ICON_* from GrandWidgetIcons.h), created on first use
    static RwTexture* GetTexture(int iconId);
    // put the glass textures on the GTA buttons; call every frame from the render thread
    static void Apply(bool bArmed);
    // ENDLESS: fire / aim buttons. Called right AFTER GTA's own CWidgetButtonAttack / Targeting update, because GTA
    // puts the weapon's own icon on the attack button there - icons that are missing in our cache (= invisible button).
    static void ApplyAttack(int weaponType);
    static void ApplyTargeting();
    static inline int iWeaponType = 0;   // weapon in the local player's hand (updated every frame)

    static inline bool bEnabled = true;
};

// ids used outside the skin file (must match the order in GrandWidgetIcons.h)
enum eGrxPublicIcon {
    GRX_PUBLIC_ICON_PASSENGER = 4,
};
