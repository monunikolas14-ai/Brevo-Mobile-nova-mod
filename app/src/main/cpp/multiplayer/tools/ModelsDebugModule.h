//
// Created on 20.11.2023.
//

#ifndef ENDLESS_MODELSDEBUGMODULE_H
#define ENDLESS_MODELSDEBUGMODULE_H


#include "DebugModule.h"

class CModelsDebugModule : public DebugModule {

public:
    static inline bool m_bEnable{};

public:
    void RenderWindow() override final;
    void RenderMenuEntry() override final;

    static void DrawModelInfo(CEntity *entity);
};


#endif //ENDLESS_MODELSDEBUGMODULE_H
