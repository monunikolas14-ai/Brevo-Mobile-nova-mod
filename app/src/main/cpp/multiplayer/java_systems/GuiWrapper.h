//
// Created on 30.07.2023.
//

#pragma once

#include "../util/CJavaWrapper.h"
#include "../vendor/raknet/NetworkTypes.h"

// ENDLESS: a Java exception that is left pending makes the NEXT JNI call abort the whole
// process ("JNI DETECTED ERROR ... with pending exception"). Always clear it right away.
static inline bool GuiJniFailed(JNIEnv* env) {
    if (env && env->ExceptionCheck()) {
        env->ExceptionDescribe();   // prints the Java stack trace to logcat
        env->ExceptionClear();
        return true;
    }
    return false;
}

template<class T>
class CGuiWrapper {
public:
    static inline   jobject thiz    = nullptr;
    static inline   jclass  clazz   = nullptr;

    static inline   bool    bIsShow = false;

public:

    /*
     * the layout should already be deleted.
     * Delete only thiz
     */
    static void DeleteCppObject() {
        auto env = CJavaWrapper::GetEnv();

        if(thiz && env) env->DeleteGlobalRef(thiz);
        thiz = nullptr;

        bIsShow = false;
    }

    static void Constructor() {
        if(clazz == nullptr) return; // Java class not in this build
        if(thiz != nullptr) return;

        auto env = CJavaWrapper::GetEnv();
        if(!env) return;

        auto constructor = env->GetMethodID(clazz, "<init>", "()V");
        if(GuiJniFailed(env) || !constructor) return;

        auto newObj = env->NewObject(clazz, constructor);
        if(GuiJniFailed(env) || !newObj) {      // constructor threw: no screen, but no crash
            if(newObj) env->DeleteLocalRef(newObj);
            return;
        }

        thiz = env->NewGlobalRef(newObj);
        env->DeleteLocalRef(newObj);

        bIsShow = (thiz != nullptr);
    }

    /*
     * Destroy full. Layout and object
     */
    static void Destroy() {
        if (thiz == nullptr || clazz == nullptr)
            return;

        bIsShow = false;

        auto env = CJavaWrapper::GetEnv();
        if(!env) { thiz = nullptr; return; }

        auto method = env->GetMethodID(clazz, "destroy", "()V");
        if(!GuiJniFailed(env) && method) {
            env->CallVoidMethod(thiz, method);
            GuiJniFailed(env);
        }

        env->DeleteGlobalRef(thiz);
        thiz = nullptr;
    }
};
