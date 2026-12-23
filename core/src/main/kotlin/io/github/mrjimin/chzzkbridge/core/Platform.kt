package io.github.mrjimin.chzzkbridge.core

import java.util.*

/** 플러그인이 제공하는 기능. 모두 아무 스레드에서나 호출됨 */
interface Platform {
    /** [text]는 MiniMessage 형식 */
    fun notify(player: UUID, text: String)

    /** 지급할 것이 생김. 다음 주기를 기다리지 않고 바로 보냄 */
    fun wake(player: UUID)

    /** 접속 중이 아니면 null. 명령어를 처리하는 스레드에서 호출됨 */
    fun playerName(player: UUID): String?

    fun sendToClient(player: UUID, data: ByteArray)

    /** 누르면 주소가 열리는 채팅 */
    fun openLink(player: UUID, text: String, url: String)
}
