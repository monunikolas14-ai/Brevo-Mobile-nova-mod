// BREVO MOBILE RP: native side of the Player Menu > Settings screen (com.enrp.game.gui.endless.NovaNative)
#include <jni.h>
#include <dlfcn.h>
#include "main.h"
#include "../CSettings.h"
#include "../CDebugInfo.h"
#include "HUD.h"
#include "../game/game.h"
#include "../game/Mobile/MobileSettings/MobileSettings.h"

extern void ApplyFPSPatch(uint8_t fps);

static bool NovaValidMs(int id) { return id >= 0 && id < (int)MS_MAX; }

static void NovaAudio(const char* sym, int volume64)
{
    void* lib = dlopen("libGTASA.so", RTLD_NOLOAD);
    if (!lib) return;
    void* fn = dlsym(lib, sym);
    if (!fn) return;
    auto* audioEngine = (uintptr_t*)(g_libGTASA + (VER_x32 ? 0x94EC9C : 0xBB65F8));
    if (volume64 < 0) volume64 = 0;
    if (volume64 > 64) volume64 = 64;
    ((void(*)(void*, int8_t))fn)(audioEngine, (int8_t)volume64);
}

extern "C" {

JNIEXPORT jint JNICALL Java_com_enrp_game_gui_endless_NovaNative_getFps(JNIEnv*, jclass) { return CSettings::m_Settings.iFPS; }

JNIEXPORT void JNICALL Java_com_enrp_game_gui_endless_NovaNative_setFps(JNIEnv*, jclass, jint fps)
{
    if (fps < 20) fps = 20;
    if (fps > 120) fps = 120;
    CSettings::m_Settings.iFPS = fps;
    CSettings::save();
    ApplyFPSPatch((uint8_t)fps);
}

// GTA mobile settings (draw distance, shadows, volumes ...). Returns -1 for an unknown id.
JNIEXPORT jint JNICALL Java_com_enrp_game_gui_endless_NovaNative_getMs(JNIEnv*, jclass, jint id, jint what)
{
    if (!NovaValidMs(id)) return -1;
    auto& s = CMobileSettings::ms_MobileSettings[id];
    switch (what) { case 1: return s.min; case 2: return s.max; default: return s.value; }
}

JNIEXPORT void JNICALL Java_com_enrp_game_gui_endless_NovaNative_setMs(JNIEnv*, jclass, jint id, jint value)
{
    if (!NovaValidMs(id)) return;
    auto& s = CMobileSettings::ms_MobileSettings[id];
    if (s.max > s.min) { if (value < s.min) value = s.min; if (value > s.max) value = s.max; }
    s.value = value;
}

// percent 0..100 -> audio engine master volume (0..64)
JNIEXPORT void JNICALL Java_com_enrp_game_gui_endless_NovaNative_setSfxVolume(JNIEnv*, jclass, jint percent)
{
    NovaAudio("_ZN12CAudioEngine22SetEffectsMasterVolumeEa", percent * 64 / 100);
}

JNIEXPORT void JNICALL Java_com_enrp_game_gui_endless_NovaNative_setMusicVolume(JNIEnv*, jclass, jint percent)
{
    NovaAudio("_ZN12CAudioEngine20SetMusicMasterVolumeEa", percent * 64 / 100);
}

// interface switches: 0 fps counter, 1 hp/armour text, 2 hide nicknames / 3d texts, 3 3d texts in vehicle, 4 damage informer
JNIEXPORT jboolean JNICALL Java_com_enrp_game_gui_endless_NovaNative_getFlag(JNIEnv*, jclass, jint which)
{
    switch (which) {
        case 0: return CSettings::m_Settings.szDebug != 0;
        case 1: return CSettings::m_Settings.iHPArmourText != 0;
        case 2: return CSettings::m_Settings.i3dTextsDisable != 0;
        case 3: return CSettings::m_Settings.iIsEnable3dTextInVehicle != 0;
        case 4: return CSettings::m_Settings.iIsEnableDamageInformer != 0;
    }
    return false;
}

JNIEXPORT void JNICALL Java_com_enrp_game_gui_endless_NovaNative_setFlag(JNIEnv*, jclass, jint which, jboolean b)
{
    switch (which) {
        case 0: CSettings::m_Settings.szDebug = b; CDebugInfo::SetDrawFPS(b); break;
        case 1: CSettings::m_Settings.iHPArmourText = b; CHUD::ToggleProgressTexts(b); break;
        case 2: CSettings::m_Settings.i3dTextsDisable = b; break;
        case 3: CSettings::m_Settings.iIsEnable3dTextInVehicle = b; break;
        case 4: CSettings::m_Settings.iIsEnableDamageInformer = b; break;
        default: return;
    }
    CSettings::save();
}

}
