//
// Created on 02.04.2024.
//
#include "JavaGui.h"
#include "game.h"

void CJavaGui::ReceivePacket(Packet *p) {
    if(!CJavaGui::clazz) return; // Java class not in this build

    //
    RakNet::BitStream bs(p->data, p->length, false);
    bs.IgnoreBits(8);

    uint32 uiId;
    int32 actionId;
    std::string data;

    bs.Read(uiId);
    bs.Read(actionId);
    bs.Read(data);
    //

    auto env = CJavaWrapper::GetEnv();
    if(!env) return;

    auto method = env->GetStaticMethodID(clazz, "receiveUiPacket", "(IILjava/lang/String;)V");
    if(!method || env->ExceptionCheck()) { env->ExceptionClear(); return; }

    jstring jdata = env->NewStringUTF( cp1251_to_utf8(data).c_str() );
    if(!jdata || env->ExceptionCheck()) { env->ExceptionClear(); return; }

    env->CallStaticVoidMethod(clazz, method, (jint)uiId, (jint)actionId, jdata);
    if(env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }

    env->DeleteLocalRef(jdata);
}

void CJavaGui::ExecuteAction(int uiId, eActionId actionId)
{
    if(!CJavaGui::clazz) return; // Java class not in this build

    auto env = CJavaWrapper::GetEnv();
    if(!env) return;

    auto method = env->GetStaticMethodID(clazz, "receiveUiPacket", "(IILjava/lang/String;)V");
    if(!method || env->ExceptionCheck()) { env->ExceptionClear(); return; }
    // ENDLESS: was passing a C string ("") where Java expects a jstring -> crash
    jstring empty = env->NewStringUTF("");
    env->CallStaticVoidMethod(clazz, method, uiId, (jint)actionId, empty);
    if(env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
    env->DeleteLocalRef(empty);
}

void CJavaGui::Create(int uiId)
{
    ExecuteAction(uiId, eActionId::ACTION_CREATE);
}

void CJavaGui::Destroy(int uiId)
{
    ExecuteAction(uiId, eActionId::ACTION_DESTROY);
}

void CJavaGui::TempToggle(int uiId, bool toggle)
{
    auto actionId = (toggle ? eActionId::ACTION_SHOW : eActionId::ACTION_HIDE);

    ExecuteAction(uiId, actionId);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_gui_NativeGui_00024Companion_nativeSendPacket(JNIEnv *env, jobject thiz, jint ui_id, jint action_id, jstring json) {

    if(!pNetGame || !pNetGame->GetRakClient()) return;

    std::string sendData;
    if(json) {
        const char* data = env->GetStringUTFChars(json, nullptr);
        if(data) {
            sendData.assign(data);
            env->ReleaseStringUTFChars(json, data);
        }
    }

    // maybe push code in main thread?
    RakNet::BitStream bs;
    bs.Write((uint8_t)      PACKET_ANDROID_GUI);
    bs.Write((uint32_t)     ui_id);
    bs.Write((uint32_t)     action_id);
    bs.Write(               sendData);

    pNetGame->GetRakClient()->Send(&bs, HIGH_PRIORITY, RELIABLE_ORDERED, 0);
}