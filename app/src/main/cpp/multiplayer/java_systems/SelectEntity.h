//
// Created on 01.05.2023.
//

#pragma once

#include <jni.h>
#include "GuiWrapper.h"


class CActionsPed : public CGuiWrapper<CActionsPed>{
public:
    static inline int           m_dwProgress    = 0;
    static inline uint16_t      m_nSelectedId   = INVALID_PLAYER_ID;
    static inline bool          bPressed        = false;

    // ENDLESS: long press target (player or vehicle), the server builds the "Available actions" menu
    static inline uint8_t       m_nTargetType   = 0;     // 0 none, 1 player, 2 vehicle
    static inline uint16_t      m_nTargetId     = 0xFFFF;
    static constexpr uint16_t   VEHICLE_TARGET  = 0xFFFE; // returned by findSelectEntity() for a vehicle
    static void sendInteractRequest();

public:
    static uint16_t findSelectEntity();
    static void drawProgress();
    static void showActions();
};
