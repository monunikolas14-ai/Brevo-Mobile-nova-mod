// BREVO MOBILE RP: login / register without any web API.
// The launcher writes the saved email + password (and the new character's sex / skin / age / origin) into
// SAMP/settings.ini, section [nova]. Right after the server sent InitGame, the client sends them to the
// gamemode in one packet; the gamemode checks or creates the account in the MySQL `accounts` table.
//
// Packet (client -> server): uint8 252 (PACKET_AUTH), uint8 100 (BREVO_RPC_AUTH),
//   uint8 emailLen, email, uint8 passLen, password, uint8 sex, uint8 age, uint8 origin, uint16 skin
#include <cstring>
#include <cstdio>
#include "main.h"
#include "net/netgame.h"
#include "vendor/ini/config.h"

#define BREVO_RPC_AUTH (100)

static void nova_copy(char *dst, size_t size, const char *src)
{
    dst[0] = 0;
    if (!src) return;
    snprintf(dst, size, "%s", src);
    // ini values can end with \r / \n
    for (size_t i = 0; dst[i]; i++) if (dst[i] == '\r' || dst[i] == '\n') { dst[i] = 0; break; }
}

void NovaAuth_Send()
{
    if (!pNetGame || !pNetGame->GetRakClient() || !g_pszStorage) return;

    char path[0x7F];
    snprintf(path, sizeof(path), "%sSAMP/settings.ini", g_pszStorage);

    ini_table_s *config = ini_table_create();
    if (!ini_table_read_from_file(config, path)) { ini_table_destroy(config); return; }

    char email[96], pass[66];
    nova_copy(email, sizeof(email), ini_table_get_entry(config, "nova", "email"));
    nova_copy(pass, sizeof(pass), ini_table_get_entry(config, "nova", "password"));
    int sex = ini_table_get_entry_as_int(config, "nova", "sex", 1);
    int age = ini_table_get_entry_as_int(config, "nova", "age", 18);
    int origin = ini_table_get_entry_as_int(config, "nova", "origin", 6);
    int skin = ini_table_get_entry_as_int(config, "nova", "skin", 78);
    ini_table_destroy(config);

    if (!email[0] || !pass[0]) return;   // started without the launcher: the gamemode shows its own dialogs

    uint8_t emailLen = (uint8_t) strlen(email);
    uint8_t passLen = (uint8_t) strlen(pass);

    RakNet::BitStream bs;
    bs.Write((uint8_t) PACKET_AUTH);
    bs.Write((uint8_t) BREVO_RPC_AUTH);
    bs.Write(emailLen);
    bs.Write(email, emailLen);
    bs.Write(passLen);
    bs.Write(pass, passLen);
    bs.Write((uint8_t) (sex == 2 ? 2 : 1));
    bs.Write((uint8_t) ((age >= 15 && age <= 90) ? age : 18));
    bs.Write((uint8_t) ((origin >= 1 && origin <= 10) ? origin : 6));
    bs.Write((uint16_t) ((skin >= 0 && skin < 20000) ? skin : 78));
    pNetGame->GetRakClient()->Send(&bs, HIGH_PRIORITY, RELIABLE_ORDERED, 0);
    Log("BREVO: auth packet sent (%s)", email);
}
