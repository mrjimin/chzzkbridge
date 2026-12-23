package io.github.mrjimin.chzzkbridge.mod

import com.terraformersmc.modmenu.api.ConfigScreenFactory
import com.terraformersmc.modmenu.api.ModMenuApi

/** Mod Menu가 있을 때만 불림. 목록의 설정 버튼으로 HUD 설정을 엶 */
class ModMenuIntegration : ModMenuApi {
    override fun getModConfigScreenFactory(): ConfigScreenFactory<*> =
        ConfigScreenFactory { parent -> ChzzkBridgeClient.settingsScreen(parent) }
}
