//
// Created on 18.09.2023.
//

#include "GameFilesCheck.h"
#include "../main.h"
#include "../util/CJavaWrapper.h"
#include "raknet/BitStream.h"
#include "net/netgame.h"

void CGameFilesCheck::RequestChecked() {
    // ENDLESS: every JNI step is checked. Before, a missing method or env made
    // CallStaticVoidMethod(null) abort the game right after "Connected. Preparing to play".
    if (!g_pJavaWrapper || !g_pJavaWrapper->activity) return;
    auto env = g_pJavaWrapper->GetEnv();
    if (!env) return;

    jclass clazz = env->GetObjectClass(g_pJavaWrapper->activity);
    if (!clazz) { env->ExceptionClear(); return; }

    jmethodID method = env->GetStaticMethodID(clazz, "requestGameFilesCheck", "()V");
    if (!method || env->ExceptionCheck()) {
        env->ExceptionClear();
        Log("GameFilesCheck: requestGameFilesCheck() not found");
        env->DeleteLocalRef(clazz);
        return;
    }
    env->CallStaticVoidMethod(clazz, method);
    if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
    env->DeleteLocalRef(clazz);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_core_Samp_00024Companion_gameFilesChecked(JNIEnv *env, jobject clazz, jboolean ok) {
    RakNet::BitStream bsSend;
    bsSend.Write((uint8_t)  ID_CUSTOM_RPC);
    bsSend.Write((uint8_t)  RPC_REQUEST_CHECK_FILES);
    bsSend.Write((uint8_t)  ok);

    if (!pNetGame || !pNetGame->GetRakClient()) return;
    pNetGame->GetRakClient()->Send(&bsSend, MEDIUM_PRIORITY, RELIABLE_SEQUENCED, 0);
}