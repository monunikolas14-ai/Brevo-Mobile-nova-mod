#include "main.h"
#include "game/game.h"
#include "game/RW/RenderWare.h"
#include "net/netgame.h"
#include "gui/gui.h"
#include "playertags.h"
#include "CSettings.h"
#include "game/Render/Sprite.h"
#include "game/Entity/Ped/Ped.h"
#include "voice/BlackList.h"
#include "voice/PluginConfig.h"
#include "voice/SpeakerList.h"
#include "game/World.h"
#include "game/Camera.h"

extern CNetGame *pNetGame;
extern CGUI *pGUI;

void CPlayerTags::Init()
{
	Log("Loading afk_icon..");
	pMuteIconTex = CUtil::LoadTextureFromDB("gui", "mute_icon");
    pSpeakIconTex = CUtil::LoadTextureFromDB("gui", "speaker_icon");
	m_pAfk_icon = CUtil::LoadTextureFromDB("samp", "afk_icon");
	m_pKeyboardIconTex = CUtil::LoadTextureFromDB("gui", "keyboard_icon");

	HealthBarBDRColor = ImColor( 0x00, 0x00, 0x00, 0xFF );

	for (int i = 0; i < MAX_PLAYERS; i++)
	{
		m_bChatBubbleStatus[i] = false;
		m_pSzText[i] = nullptr;
		m_pSzTextWithoutColors[i] = nullptr;
	}
}

#include <algorithm>
void CPlayerTags::Render() {
	if (!pNetGame->m_bShowPlayerTags || CSettings::m_Settings.i3dTextsDisable)
		return;

	RenderActors();

	static CVector vecPos;
	for(auto &pair : CPlayerPool::spawnedPlayers) {
		auto &pPlayer = pair.second;
		auto playerId = pair.first;

		if (!pPlayer->m_bShowNameTag || pPlayer->GetPlayerPed()->m_pPed->m_bOffscreen)
			continue;

		auto pPlayerPed = pPlayer->GetPlayerPed();

		float distFromCam = pPlayerPed->m_pPed->GetDistanceFromCamera();

		if (m_bChatBubbleStatus[playerId]) {
			if (distFromCam > m_fDistance[playerId]) {
				ResetChatBubble(playerId);
			} else {
				pPlayerPed->m_pPed->GetBonePosition(&vecPos, BONE_JAW, false);
				DrawChatBubble(playerId, &vecPos, distFromCam);
			}

			if (GetTickCount() - m_dwStartTime[playerId] >= m_dwTime[playerId]) {
				ResetChatBubble(playerId);
			}
		}

		if (distFromCam <= pNetGame->m_fNameTagDrawDistance) {
			pPlayerPed->m_pPed->GetBonePosition(&vecPos, BONE_JAW, false);

			if (!pNetGame->m_bNameTagLOS || CWorld::GetIsLineOfSightClear(vecPos, CCamera::Get().GetPosition(), true, false, false, true, false, false, false)) {
				// ENDLESS: name, family box, HP, [ADMIN] [id] [level]
				DrawFull(&vecPos, playerId, &distFromCam, pPlayer);
			}
		}
	}
}

void CPlayerTags::RenderActors() {

	static CVector vecPos;
	for (auto & pair : CActorPool::list) {

		auto &pActor = pair.second;
		auto &pPed = pActor->m_pPed;

		float distFromCam = pPed->GetDistanceFromCamera();

        if(pPed->m_bOffscreen)
            continue;

		if (distFromCam <= pNetGame->m_fNameTagDrawDistance) {
			pPed->GetBonePosition(&vecPos, BONE_JAW, false);

			if (!pNetGame->m_bNameTagLOS || CWorld::GetIsLineOfSightClear(vecPos, CCamera::Get().GetPosition(), false, false, false, false, false, false, false)) {
				vecPos.z += 0.25f + (distFromCam * 0.0475f);

                CVector sceenPos;
                if(!CSprite::CalcScreenCoors(vecPos, &sceenPos, nullptr, nullptr, false, true))
                    return;

				static char szNickBuf[255];
				memset(szNickBuf, 0, sizeof(szNickBuf));
				sprintf(szNickBuf, "%s", pActor->m_szName);

                const auto textSize = ImGui::CalcTextSize(szNickBuf);

                ImVec2 pos(sceenPos.x - textSize.x / 2, sceenPos.y);

                pGUI->RenderText(pos, 0xFFFFFFFF, true, szNickBuf);

                DrawHealthAndArmour(
                        &sceenPos,
                        pActor->m_pPed->m_fHealth,
                        pActor->m_pPed->m_fArmour
                        );
				//Draw(&vecPos, szNickBuf, &distFromCam, pPlayer);
			}
		}
	}
}


void TextWithColors(ImVec2 pos, ImColor col, const char* szStr, const char* szStrWithoutColors = nullptr);

void FilterColors(char* szStr);

void CPlayerTags::AddChatBubble(PLAYERID playerId, char* szText, uint32_t dwColor, float fDistance, uint32_t dwTime)
{
	if (m_bChatBubbleStatus[playerId])
	{
		ResetChatBubble(playerId);
		m_dwColors[playerId] = dwColor;
		m_fDistance[playerId] = fDistance;
		m_dwTime[playerId] = dwTime;
		m_dwStartTime[playerId] = GetTickCount();
		m_bChatBubbleStatus[playerId] = 1;
		m_fTrueX[playerId] = -1.0f;
		cp1251_to_utf8(m_pSzText[playerId], szText);
		cp1251_to_utf8(m_pSzTextWithoutColors[playerId], szText);
		FilterColors(m_pSzTextWithoutColors[playerId]);
		const char* pText = m_pSzTextWithoutColors[playerId];
		m_iOffset[playerId] = 0;
		while (*pText)
		{
			if (*pText == '\n')
			{
				m_iOffset[playerId]++;
			}
			pText++;
		}
		return;
	}
	m_dwColors[playerId] = dwColor;
	m_fDistance[playerId] = fDistance;
	m_dwTime[playerId] = dwTime;
	m_dwStartTime[playerId] = GetTickCount();
	m_bChatBubbleStatus[playerId] = 1;
	m_fTrueX[playerId] = -1.0f;
	m_pSzText[playerId] = new char[1024];
	m_pSzTextWithoutColors[playerId] = new char[1024];
	cp1251_to_utf8(m_pSzText[playerId], szText);
	cp1251_to_utf8(m_pSzTextWithoutColors[playerId], szText);
	FilterColors(m_pSzTextWithoutColors[playerId]);
	const char* pText = m_pSzTextWithoutColors[playerId];
	m_iOffset[playerId] = 0;
	while (*pText)
	{
		if (*pText == '\n')
		{
			m_iOffset[playerId]++;
		}
		pText++;
	}
}

void CPlayerTags::ResetChatBubble(PLAYERID playerId)
{
	if (m_bChatBubbleStatus[playerId])
	{
		m_dwTime[playerId] = 0;
	}
	m_bChatBubbleStatus[playerId] = 0;
}

void CPlayerTags::DrawChatBubble(PLAYERID playerId, CVector* vec, float fDistance)
{
	CVector TagPos;

	TagPos = vec;

	//TagPos.z = vec->Z;
	TagPos.z += 0.45f + (fDistance * 0.0675f) + ((float)m_iOffset[playerId] * pGUI->ScaleY(0.35f));

	CVector Out;

	CSprite::CalcScreenCoors(TagPos, &Out, nullptr, nullptr, false, false);

	if (Out.z < 1.0f)
		return;

	// name (id)
	ImVec2 pos = ImVec2(Out.x, Out.y);

	if (m_fTrueX[playerId] < 0)
	{
		char* curBegin = m_pSzTextWithoutColors[playerId];
		char* curPos = m_pSzTextWithoutColors[playerId];
		while (*curPos != '\0')
		{
			if (*curPos == '\n')
			{
				float width = ImGui::CalcTextSize(curBegin, (char*)(curPos - 1)).x;
				if (width > m_fTrueX[playerId])
				{
					m_fTrueX[playerId] = width;
				}

				curBegin = curPos + 1;
			}

			curPos++;
		}

		if (m_fTrueX[playerId] < 0)
		{
			m_fTrueX[playerId] = ImGui::CalcTextSize(m_pSzTextWithoutColors[playerId]).x;
		}
		//Log("m_fTrueX = %f", m_pTextLabels[x]->m_fTrueX);
	}

	pos.x -= (m_fTrueX[playerId] / 2);

	TextWithColors(pos, __builtin_bswap32(m_dwColors[playerId]), m_pSzText[playerId]);
}

void CPlayerTags::DrawHealthAndArmour(CVector* screenPos, float health, float armour) {

	if (health < 0.0f)
		return;


	HealthBarColor = ImColor(0xB9, 0x22, 0x28, 0xFF);
	HealthBarBGColor = ImColor(0x4B, 0x0B, 0x14, 0xFF);

	const float fWidth = pGUI->ScaleX(60.0f);
	const float fHeight = pGUI->ScaleY(10.0f);
	const float fOutline = static_cast<float>(CSettings::m_Settings.iFontOutline);

	// top left
	HealthBarBDR1 = ImVec2(screenPos->x - ((fWidth / 2) + fOutline), screenPos->y + (pGUI->GetFontSize() * 1.2f));
	// bottom right
	HealthBarBDR2 = ImVec2(screenPos->x + ((fWidth / 2) + fOutline), screenPos->y + (pGUI->GetFontSize() * 1.2f) + fHeight);

	// top left
	HealthBarBG1 = ImVec2(HealthBarBDR1.x + fOutline, HealthBarBDR1.y + fOutline);
	// bottom right
	HealthBarBG2 = ImVec2(HealthBarBDR2.x - fOutline, HealthBarBDR2.y - fOutline);

	// top left
	HealthBar1 = HealthBarBG1;
	// bottom right
	HealthBar2.y = HealthBarBG2.y;

	if (health > 100.0f)
		health = 100.0f;

	health *= fWidth / 100.0f;
	health -= (fWidth / 2);
	HealthBar2.x = screenPos->x + health;

	if (armour > 0.0f)
	{
		HealthBarBDR1.y += 13.0f;
		HealthBarBDR2.y += 13.0f;
		HealthBarBG1.y += 13.0f;
		HealthBarBG2.y += 13.0f;
		HealthBar1.y += 13.0f;
		HealthBar2.y += 13.0f;
	}

	ImGui::GetForegroundDrawList()->AddRectFilled(HealthBarBDR1, HealthBarBDR2, HealthBarBDRColor);
	ImGui::GetForegroundDrawList()->AddRectFilled(HealthBarBG1, HealthBarBG2, HealthBarBGColor);
	ImGui::GetForegroundDrawList()->AddRectFilled(HealthBar1, HealthBar2, HealthBarColor);

	// Armour Bar
	if (armour > 0.0f)
	{
		HealthBarBDR1.y -= 13.0f;
		HealthBarBDR2.y -= 13.0f;
		HealthBarBG1.y -= 13.0f;
		HealthBarBG2.y -= 13.0f;
		HealthBar1.y -= 13.0f;
		HealthBar2.y -= 13.0f;

		HealthBarColor = ImColor(200, 200, 200, 255);
		HealthBarBGColor = ImColor(40, 40, 40, 255);

		if (armour > 100.0f)
			armour = 100.0f;

		armour *= fWidth / 100.0f;
		armour -= (fWidth / 2);
		HealthBar2.x = screenPos->x + armour;

		ImGui::GetForegroundDrawList()->AddRectFilled(HealthBarBDR1, HealthBarBDR2, HealthBarBDRColor);
		ImGui::GetForegroundDrawList()->AddRectFilled(HealthBarBG1, HealthBarBG2, HealthBarBGColor);
		ImGui::GetForegroundDrawList()->AddRectFilled(HealthBar1, HealthBar2, HealthBarColor);
	}
}

void CPlayerTags::Draw(CVector* tagPpos, const char* szName, const float *distFromCam, CRemotePlayer* pPlayer)
{
    tagPpos->z += 0.25f + (*distFromCam * 0.0475f);

    CVector Out;
    if(!CSprite::CalcScreenCoors(*tagPpos, &Out, nullptr, nullptr, false, true))
		return;

    const auto textSize = ImGui::CalcTextSize(szName);

    ImVec2 pos(Out.x - textSize.x / 2, Out.y);

    pGUI->RenderText(pos, __builtin_bswap32(pPlayer->GetPlayerColor() | (0x000000FF)), true, szName);

    // TAG
	if(pPlayer->m_nTag > CRemotePlayer::eTags::NONE && pPlayer->m_nTag <= CRemotePlayer::eTags::Developer) {
		auto tagText = CRemotePlayer::tagsName[pPlayer->m_nTag];
		ImVec2 textSize = ImGui::CalcTextSize(tagText.c_str());

		const ImVec2 backsize = ImVec2(textSize.x + 12, textSize.y + 5);
		const ImVec2 backPos = ImVec2(pos.x - (backsize.x + 12), pos.y - 2);

		ImGui::GetForegroundDrawList()->AddRectFilled(
				backPos,
				backPos + backsize,
				CRemotePlayer::tagsColors[pPlayer->m_nTag],
				8.0f,
				ImDrawFlags_RoundCornersAll
		);


		ImVec2 textPos = CGUI::GetCenterOf(backPos, backsize, textSize);
		ImGui::GetForegroundDrawList()->AddText(textPos, IM_COL32(0, 0, 0, 255), tagText.c_str());
	}

	DrawHealthAndArmour(&Out,
						pPlayer->m_fCurrentHealth,
						pPlayer->m_fCurrentArmor
						);

    // AFK Icon
    if (pPlayer->IsAFK())
    {
        ImVec2 a(HealthBarBDR1.x - (pGUI->GetFontSize() * 1.4f), HealthBarBDR1.y);
        ImVec2 b(a.x + (pGUI->GetFontSize() * 1.3f), a.y + (pGUI->GetFontSize() * 1.3f));
        ImGui::GetForegroundDrawList()->AddImage((ImTextureID)m_pAfk_icon->raster, a, b);
    }

    const ImVec2 kbPos(Out.x + (textSize.x / 2) + float(pPlayer->m_nKeyBoardStat / 5) + 5 , Out.y);

    if (pPlayer->m_bKeyboardOpened)
    {
        pPlayer->m_nKeyBoardStat ++;
		if(pPlayer->m_nKeyBoardStat == 50)
            pPlayer->m_nKeyBoardStat = 0;

        ImGui::GetForegroundDrawList()->AddImage((ImTextureID)m_pKeyboardIconTex->raster, kbPos, ImVec2(kbPos.x + pGUI->GetFontSize() * 1.3f, kbPos.y + pGUI->GetFontSize() * 1.3f));
    }
	if(BlackList::IsPlayerBlocked(pPlayer->GetID())) {
		ImVec2 a(Out.x + (textSize.x / 2) + 10, Out.y - (Voice::PluginConfig::kDefValSpeakerIconSize / 5));
        if(pPlayer->m_bKeyboardOpened)
            a.x = kbPos.x + pGUI->GetFontSize() * 1.3f + 10.f;

		const ImVec2 b = ImVec2(a.x + Voice::PluginConfig::kDefValSpeakerIconSize, a.y + Voice::PluginConfig::kDefValSpeakerIconSize);

		ImGui::GetBackgroundDrawList()->AddImage((ImTextureID)pMuteIconTex->raster, a, b);
	}
    for(const auto& playerStream : Voice::SpeakerList::playerStreams[pPlayer->GetID()])
    {
        if(playerStream.second.GetType() == Voice::StreamType::LocalStreamAtPlayer)
        {
            const ImVec2 a(Out.x + (textSize.x / 2) + 10, Out.y - (Voice::PluginConfig::kDefValSpeakerIconSize / 5) );
            const ImVec2 b = ImVec2(a.x + Voice::PluginConfig::kDefValSpeakerIconSize, a.y + Voice::PluginConfig::kDefValSpeakerIconSize);

            ImGui::GetBackgroundDrawList()->AddImage((ImTextureID)pSpeakIconTex->raster, a, b);
        }
    }
}



// =====================================================================================================
//  ENDLESS name tag (top -> bottom):
//      Name_Surname
//      [ Family name ]          dark box, only when the player is in a family
//      ======== HP ========     (+ armour bar)
//      [ADMIN] [ 12 ] [31 LVL]  red ADMIN box only for admins, then player id, then level
//  Family / admin / level come from the server (force.pwn PTag_* -> custom RPC 320). Until that data
//  arrives (or on a server without it) the tag shows name, HP and the id.
// =====================================================================================================
void CPlayerTags::SetPlayerInfo(PLAYERID playerId, const char* name, bool admin, int level, const char* family)
{
	if (playerId >= MAX_PLAYERS) return;
	auto& t = m_TagInfo[playerId];
	t.admin = admin;
	t.level = level;
	snprintf(t.name, sizeof(t.name), "%s", name ? name : "");
	snprintf(t.family, sizeof(t.family), "%s", family ? family : "");
	t.valid = true;
}

void CPlayerTags::ClearPlayerInfo(PLAYERID playerId)
{
	if (playerId >= MAX_PLAYERS) return;
	m_TagInfo[playerId] = PlayerTagInfo{};
}

void CPlayerTags::DrawChip(ImDrawList* dl, ImVec2 pos, const char* text, ImU32 bg, ImU32 fg, ImVec2 size)
{
	dl->AddRectFilled(pos, ImVec2(pos.x + size.x, pos.y + size.y), bg, size.y * 0.18f);
	const ImVec2 ts = ImGui::CalcTextSize(text);
	dl->AddText(ImVec2(pos.x + (size.x - ts.x) / 2.0f, pos.y + (size.y - ts.y) / 2.0f), fg, text);
}

void CPlayerTags::DrawFull(CVector* tagPpos, PLAYERID playerId, const float *distFromCam, CRemotePlayer* pPlayer)
{
	tagPpos->z += 0.25f + (*distFromCam * 0.0475f);

	CVector Out;
	if (!CSprite::CalcScreenCoors(*tagPpos, &Out, nullptr, nullptr, false, true))
		return;

	auto* dl = ImGui::GetForegroundDrawList();
	const float fs = pGUI->GetFontSize();
	const char* name = CPlayerPool::GetPlayerName(playerId);

	// server data only counts for the player it was sent for (ids are reused after a quit)
	const PlayerTagInfo* info = nullptr;
	if (playerId < MAX_PLAYERS && m_TagInfo[playerId].valid && name && strcmp(m_TagInfo[playerId].name, name) == 0)
		info = &m_TagInfo[playerId];
	const bool hasFamily = info && info->family[0] != '\0';

	const float padX = fs * 0.45f;
	const float rowH = fs * 1.25f;          // family box / chip height
	const float gap = fs * 0.22f;
	const float barH = pGUI->ScaleY(10.0f) + (pPlayer->m_fCurrentArmor > 0.0f ? 13.0f : 0.0f);

	// everything is stacked upwards from the old anchor, so the bottom row stays above the head
	const float total = fs * 1.15f + (hasFamily ? rowH + gap : 0.0f) + barH + gap + rowH;
	float y = Out.y - total + fs * 1.2f + barH;

	// 1) name
	const ImVec2 nameSize = ImGui::CalcTextSize(name ? name : "");
	ImVec2 namePos(Out.x - nameSize.x / 2.0f, y);
	pGUI->RenderText(namePos, __builtin_bswap32(pPlayer->GetPlayerColor() | (0x000000FF)), true, name ? name : "");
	const ImVec2 nameTopLeft = namePos;
	y += fs * 1.15f;

	// 2) family name in a dark box
	if (hasFamily) {
		const ImVec2 ts = ImGui::CalcTextSize(info->family);
		const ImVec2 box(ts.x + padX * 2.0f, rowH);
		const ImVec2 p0(Out.x - box.x / 2.0f, y);
		dl->AddRectFilled(p0, ImVec2(p0.x + box.x, p0.y + box.y), IM_COL32(18, 18, 22, 185), rowH * 0.15f);
		dl->AddText(ImVec2(p0.x + padX, p0.y + (rowH - ts.y) / 2.0f), IM_COL32(255, 255, 255, 255), info->family);
		y += rowH + gap;
	}

	// 3) health (+ armour) bar - DrawHealthAndArmour puts the bar 1.2 font sizes below the given point
	CVector barAnchor = Out;
	barAnchor.y = y - fs * 1.2f;
	DrawHealthAndArmour(&barAnchor, pPlayer->m_fCurrentHealth, pPlayer->m_fCurrentArmor);
	y += barH + gap;

	// 4) [ADMIN] [id] [level]
	char idText[16], lvlText[24];
	snprintf(idText, sizeof(idText), "%d", (int)playerId);
	snprintf(lvlText, sizeof(lvlText), "%d LVL", info ? info->level : 0);
	const bool showAdmin = info && info->admin;
	const bool showLevel = info && info->level > 0;

	const ImVec2 sAdmin(ImGui::CalcTextSize("ADMIN").x + padX * 2.0f, rowH);
	const ImVec2 sId(ImGui::CalcTextSize(idText).x + padX * 2.0f, rowH);
	const ImVec2 sLvl(ImGui::CalcTextSize(lvlText).x + padX * 2.0f, rowH);
	const float chipGap = fs * 0.25f;
	float rowW = sId.x;
	if (showAdmin) rowW += sAdmin.x + chipGap;
	if (showLevel) rowW += sLvl.x + chipGap;

	float x = Out.x - rowW / 2.0f;
	if (showAdmin) {
		DrawChip(dl, ImVec2(x, y), "ADMIN", IM_COL32(229, 57, 53, 235), IM_COL32(255, 255, 255, 255), sAdmin);
		x += sAdmin.x + chipGap;
	}
	DrawChip(dl, ImVec2(x, y), idText, IM_COL32(24, 24, 28, 225), IM_COL32(255, 255, 255, 255), sId);
	x += sId.x + chipGap;
	if (showLevel)
		DrawChip(dl, ImVec2(x, y), lvlText, IM_COL32(245, 197, 24, 240), IM_COL32(20, 16, 4, 255), sLvl);

	// old VIP / YouTube / ... tag of the server, left of the name (unchanged)
	if (pPlayer->m_nTag > CRemotePlayer::eTags::NONE && pPlayer->m_nTag <= CRemotePlayer::eTags::Developer) {
		auto tagText = CRemotePlayer::tagsName[pPlayer->m_nTag];
		ImVec2 textSize = ImGui::CalcTextSize(tagText.c_str());
		const ImVec2 backsize = ImVec2(textSize.x + 12, textSize.y + 5);
		const ImVec2 backPos = ImVec2(nameTopLeft.x - (backsize.x + 12), nameTopLeft.y - 2);
		dl->AddRectFilled(backPos, backPos + backsize, CRemotePlayer::tagsColors[pPlayer->m_nTag], 8.0f, ImDrawFlags_RoundCornersAll);
		ImVec2 textPos = CGUI::GetCenterOf(backPos, backsize, textSize);
		dl->AddText(textPos, IM_COL32(0, 0, 0, 255), tagText.c_str());
	}

	// AFK / typing / voice icons next to the health bar (same as before)
	if (pPlayer->IsAFK())
	{
		ImVec2 a(HealthBarBDR1.x - (fs * 1.4f), HealthBarBDR1.y);
		ImVec2 b(a.x + (fs * 1.3f), a.y + (fs * 1.3f));
		if (m_pAfk_icon) dl->AddImage((ImTextureID)m_pAfk_icon->raster, a, b);
	}

	// typing / blocked / speaking icons right of the name (same as the old tag)
	const ImVec2 kbPos(Out.x + (nameSize.x / 2) + float(pPlayer->m_nKeyBoardStat / 5) + 5, nameTopLeft.y);
	if (pPlayer->m_bKeyboardOpened)
	{
		pPlayer->m_nKeyBoardStat++;
		if (pPlayer->m_nKeyBoardStat == 50) pPlayer->m_nKeyBoardStat = 0;
		if (m_pKeyboardIconTex)
			dl->AddImage((ImTextureID)m_pKeyboardIconTex->raster, kbPos, ImVec2(kbPos.x + fs * 1.3f, kbPos.y + fs * 1.3f));
	}
	if (BlackList::IsPlayerBlocked(pPlayer->GetID()) && pMuteIconTex) {
		ImVec2 a(Out.x + (nameSize.x / 2) + 10, nameTopLeft.y - (Voice::PluginConfig::kDefValSpeakerIconSize / 5));
		if (pPlayer->m_bKeyboardOpened) a.x = kbPos.x + fs * 1.3f + 10.f;
		const ImVec2 b(a.x + Voice::PluginConfig::kDefValSpeakerIconSize, a.y + Voice::PluginConfig::kDefValSpeakerIconSize);
		ImGui::GetBackgroundDrawList()->AddImage((ImTextureID)pMuteIconTex->raster, a, b);
	}
	for (const auto& playerStream : Voice::SpeakerList::playerStreams[pPlayer->GetID()])
	{
		if (playerStream.second.GetType() == Voice::StreamType::LocalStreamAtPlayer && pSpeakIconTex)
		{
			const ImVec2 a(Out.x + (nameSize.x / 2) + 10, nameTopLeft.y - (Voice::PluginConfig::kDefValSpeakerIconSize / 5));
			const ImVec2 b(a.x + Voice::PluginConfig::kDefValSpeakerIconSize, a.y + Voice::PluginConfig::kDefValSpeakerIconSize);
			ImGui::GetBackgroundDrawList()->AddImage((ImTextureID)pSpeakIconTex->raster, a, b);
		}
	}
}
