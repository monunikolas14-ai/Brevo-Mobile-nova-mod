//
// Created on 03.07.2023.
//

#include "ChooseSpawn.h"
#include "raknet/BitStream.h"
#include "util/CJavaWrapper.h"
#include "net/netgame.h"

void CChooseSpawn::Update(int organization, int station, int exit, int garage, int house, int family){
    if(!CChooseSpawn::clazz) return; // Java class not in this build

    auto env = CJavaWrapper::GetEnv();
    if(!env) return;
    GuiJniFailed(env); // never start with a pending exception

    if(!thiz)
        Constructor();

    if(!thiz) return;

    auto method = env->GetMethodID(clazz, "update", "(ZZZZZZ)V");
    if(GuiJniFailed(env) || !method) return;

    env->CallVoidMethod(thiz, method,
                        (jboolean)(organization != 0), (jboolean)(station != 0),
                        (jboolean)(exit != 0), (jboolean)(garage != 0), (jboolean)(house != 0), (jboolean)(family != 0));
    GuiJniFailed(env);
}

void CChooseSpawn::packetToggle(Packet *p) {
    if(!p || !p->data || p->length < 6) return; // u8 id + u32 rpc + u8 toggle at least

    RakNet::BitStream bs((unsigned char *) p->data, p->length, false);
    bs.IgnoreBits(40);

    uint8_t toggle = 0;
    uint8_t organization = 0;
    uint8_t station = 1;
    uint8_t exit = 0;
    uint8_t garage = 0;
    uint8_t house = 0;
    uint8_t family = 0;

    if(!bs.Read(toggle)) return;
    // older / shorter packets: missing flags keep the defaults above
    bs.Read(organization);
    bs.Read(station);
    bs.Read(exit);
    bs.Read(garage);
    bs.Read(house);
    bs.Read(family);

    if (toggle == 1) {
        CChooseSpawn::Update(organization, station, exit, garage, house, family);
    } else if (toggle == 0) {
        CChooseSpawn::Destroy();
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_gui_ChooseSpawn_nativeSendClick(JNIEnv *env, jobject thiz, jint spawn_id) {
    if(!pNetGame || !pNetGame->GetRakClient()) return;
    if(spawn_id < 1 || spawn_id > 6) return;
    pNetGame->SendCustomPacket(253, RPC_TOGGLE_CHOOSE_SPAWN, (uint8_t)spawn_id);
}
