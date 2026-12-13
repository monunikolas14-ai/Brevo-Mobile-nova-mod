//
// Created on 24.01.2023.
//

#include <jni.h>
#include "CLoader.h"
#include "util/patch.h"
#include "crashlytics.h"
#include "CSettings.h"
#include "net/netgame.h"
#include "java_systems/Speedometr.h"
#include "java_systems/Donate.h"
#include "java_systems/ObjectEditor.h"
#include "java_systems/Styling.h"
#include "java_systems/TireShop.h"
#include "java_systems/casino/Dice.h"
#include "java_systems/TheftAuto.h"
#include "java_systems/casino/Baccarat.h"
#include "java_systems/Tab.h"
#include "java_systems/SelectEntity.h"
#include "java_systems/AdminRecon.h"
#include "java_systems/DailyReward.h"
#include "java_systems/AutoShop.h"
#include "java_systems/TechInspect.h"
#include "java_systems/AucContainer.h"
#include "java_systems/ChooseSpawn.h"
#include "java_systems/casino/LuckyWheel.h"
#include "java_systems/casino/Chip.h"
#include "java_systems/Treasure.h"
#include "gui/GiftNotify.h"
#include "java_systems/FurnitureFactory.h"
#include "java_systems/Samwill.h"
#include "java_systems/GunStore.h"
#include "java_systems/Achivments.h"
#include "java_systems/OilFactory.h"
#include "java_systems/FuelStation.h"
#include "java_systems/RadialMenu.h"
#include "java_systems/Authorization.h"
#include "java_systems/ArmyGame.h"
#include "java_systems/Medic.h"
#include "java_systems/Inventory.h"
#include "java_systems/GuiWrapper.h"
#include "java_systems/mine/MineGame1.h"
#include "java_systems/mine/MineGame2.h"
#include "java_systems/mine/MineGame3.h"
#include "java_systems/SkinShop.h"
#include "java_systems/Registration.h"
#include "java_systems/Taxi.h"
#include "java_systems/Race.h"
#include "java_systems/BattlePass.h"
#include "java_systems/Milk.h"
#include "GuiWrapper.h"
#include "MagicStore.h"
#include "SnapShotsWrapper.h"
#include "Monologue.h"
#include "MiningStore.h"
#include "BuyPlate.h"
#include "BusStation.h"
#include "WarPoints.h"
#include "BattlePassBuy.h"
#include "JavaGui.h"

void CLoader::loadBassLib()
{
   // LoadBassLibrary();
   // BASS_Init(-1, 44100, BASS_DEVICE_MONO | BASS_DEVICE_3D);
    //BASS_Set3DFactors(1, 0.15, 0);
    //BASS_Apply3D();
}

void CLoader::initCrashLytics()
{
    firebase::crashlytics::SetCustomKey("build data", __DATE__);
    firebase::crashlytics::SetCustomKey("build time", __TIME__);

    firebase::crashlytics::SetUserId(CSettings::m_Settings.szNickName);
    firebase::crashlytics::SetCustomKey("Nick", CSettings::m_Settings.szNickName);

    char str[100];

    sprintf(str, "0x%x", g_libGTASA);
    firebase::crashlytics::SetCustomKey("libGTASA.so", str);

    sprintf(str, "0x%x", g_libSAMP);
    firebase::crashlytics::SetCustomKey("libsamp.so", str);
//
//    sprintf(str, "0x%x", libc);
//    firebase::crashlytics::SetCustomKey("libc.so", str);
}

void CLoader::loadSetting()
{
    CSettings::LoadSettings(nullptr);
}

jclass LinkJavaClass(jclass localObj) {
    auto env = CJavaWrapper::GetEnv();
    // FindClass() of a class that is not in this APK returns NULL and leaves a pending
    // ClassNotFoundException. Clear it, otherwise System.loadLibrary("multiplayer") fails
    // and the game crashes on start. Features of missing classes are simply disabled (clazz == nullptr).
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }
    if (localObj == nullptr) {
        return nullptr;
    }
    auto globalRef = (jclass)env->NewGlobalRef(localObj);
    env->DeleteLocalRef(localObj);
    return globalRef;
}


void CLoader::initJavaClasses(JavaVM* pjvm) {
    JNIEnv* env = nullptr;
    (void)pjvm->GetEnv((void**)&env, JNI_VERSION_1_6);

    CJavaGui::clazz = LinkJavaClass(env->FindClass("com/enrp/game/NewUiList"));

    CBattlePassBuy::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/battle_pass/BattlePassBuy"));
    CWarPoints::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/WarPoints"));
    CBusStation::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/BusStation"));
    CBattlePass::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/battle_pass/BattlePass"));
    CBuyPlate::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/BuyPlate"));
    CMiningStore::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/MiningStore"));
    CMonologue::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Monologue"));
    SnapShotsWrapper::clazz = LinkJavaClass(env->FindClass("com/enrp/game/EntitySnaps"));
    CRace::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Race"));
    CMagicStore::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/magicStore/MagicStore"));
    CTaxi::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Taxi"));
    CRegistration::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Registration"));
    CSkinShop::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/SkinAndAcsShop"));
    CMineGame3::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/MineGame3"));
    CMineGame2::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/MineGame2"));
    CMineGame1::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/MineGame1"));
    CInventory::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/inventory/Inventory"));
    CMedic::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/PreDeath"));
    CArmyGame::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/ArmyGame"));
    CAuthorization::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Authorization"));
    CRadialMenu::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/RadialMenu"));
    CFuelStation::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/FuelStation"));
    COilFactory::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/fillingGames/OilFactory"));
    CMilk::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/fillingGames/Milk"));
    CAchivments::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/achivments/Achivments"));
    CGunStore::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/GunShop"));
    CSamwill::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Samwill"));
    CFurnitureFactory::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/FurnitureFactory"));
    CGiftNotify::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/GiftNotify"));
    CTreasure::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/treasure/Treasure"));
    CChip::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/casino/BuySellChip"));
    CLuckyWheel::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/casino/LuckyWheel"));
    CChooseSpawn::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/ChooseSpawn"));
    CAucContainer::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/AucContainer"));
    CTechInspect::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/TechIspect"));
    CAutoShop::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/AutoShop"));
    CDailyReward::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/DailyReward"));
    CAdminRecon::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/AdminRecon"));
    CTab::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/tab/Tab"));
    CSpeedometr::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/Speedometer"));
    CDonate::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/donate/Donate"));
    CObjectEditor::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/AttachEdit"));
    CStyling::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/styling/Styling"));
    CTireShop::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/tire_shop/TireShop"));
    CDice::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/casino/Dice"));
    CTheftAuto::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/theft_auto/TheftAuto"));
    CBaccarat::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/CasinoBaccarat"));
    CActionsPed::clazz = LinkJavaClass(env->FindClass("com/enrp/game/gui/ActionsPed"));
}


