//
// Created on 17.02.2024.
//

#include "BattlePassBuy.h"
#include "net/netgame.h"

void CBattlePassBuy::Show(jlong endDate) {
    if(!CBattlePassBuy::clazz) return; // Java class not in this build

    if(!thiz)
        Constructor();

    auto env = CJavaWrapper::GetEnv();

   // clazz = env->FindClass("com/enrp/game/gui/battle_pass/BattlePassBuy");
    auto method = env->GetMethodID(clazz, "show", "(J)V");
    env->CallVoidMethod(thiz, method, endDate);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_gui_battle_1pass_BattlePassBuy_nativeOnClosed(JNIEnv *env, jobject thiz) {
    CBattlePassBuy::DeleteCppObject();
}