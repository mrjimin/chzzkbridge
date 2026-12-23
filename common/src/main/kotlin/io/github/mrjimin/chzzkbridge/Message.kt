package io.github.mrjimin.chzzkbridge

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

sealed interface Message {
    data class Hello(val version: Int) : Message

    data class OpenLogin(
        val url: String,
        val state: String,
        /** 모드가 콜백을 받을 포트와 경로 */
        val port: Int = Protocol.CALLBACK_PORT,
        val path: String = Protocol.CALLBACK_PATH,
    ) : Message

    data class LoginCode(val code: String, val state: String) : Message

    data class Deliver(
        val id: String,
        val kind: EventKind,
        val donor: String,
        val amount: Int,
        val months: Int,
        val tier: String,
        val text: String,
        /** 프록시가 보낼 때 채우는 대상 서버 이름 */
        val server: String = "",
        /** 보낼 때 rewards 폴더에서 채움 */
        val actions: List<Action> = emptyList(),
        /** 테스트 전용. "action:id" 또는 "reward:id" */
        val force: String = "",
        /** 후원자 채널 ID. 익명 후원은 "anonymous" */
        val donorId: String = "",
        val video: Boolean = false,
    ) : Message

    data class Ack(val id: String) : Message

    /** 모드에 저장할 후원·구독 기록 */
    data class History(
        val id: String,
        val kind: EventKind,
        val donor: String,
        val amount: Int,
        val months: Int,
        val text: String,
        val donorId: String = "",
    ) : Message

    /** 모드 HUD에 지금 띄울 한 줄. [value]는 치즈 금액 또는 구독 개월 */
    data class Feed(
        val kind: FeedKind,
        val name: String,
        val value: Int,
        val text: String,
        /** 채팅의 `{:id:}` 이모티콘 ID와 이미지 주소 */
        val emojis: Map<String, String> = emptyMap(),
    ) : Message

    /** 모드가 채팅을 HUD에 그리면 true. 서버는 게임 채팅에 중복으로 보내지 않음 */
    data class ClientPrefs(val chatInHud: Boolean, val quizInHud: Boolean) : Message

    /** 모드에 알리는 서버 기능 */
    data class ServerInfo(val quiz: Boolean) : Message

    /** 후원 목표. [target]이 0이면 목표 없음, [current]가 [target] 이상이면 달성 */
    data class Goal(val title: String, val current: Int, val target: Int) : Message

    /** 모드의 `/치지직제보`가 서버 상태를 물음 */
    data object ReportRequest : Message

    data class Report(val text: String) : Message

    /** `/치지직 화면`: 모드의 설정 화면 열기 */
    data object OpenSettings : Message

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            when (this) {
                is Hello -> {
                    out.writeByte(1)
                    out.writeInt(version)
                }
                is OpenLogin -> {
                    out.writeByte(2)
                    out.writeUTF(url)
                    out.writeUTF(state)
                    out.writeInt(port)
                    out.writeUTF(path)
                }
                is LoginCode -> {
                    out.writeByte(3)
                    out.writeUTF(code)
                    out.writeUTF(state)
                }
                is Deliver -> {
                    out.writeByte(4)
                    out.writeUTF(id)
                    out.writeByte(kind.ordinal)
                    out.writeUTF(donor.take(Protocol.MAX_TEXT))
                    out.writeInt(amount)
                    out.writeInt(months)
                    out.writeUTF(tier.take(Protocol.MAX_TEXT))
                    out.writeUTF(text.take(Protocol.MAX_TEXT))
                    out.writeUTF(server)
                    out.writeInt(actions.size)
                    actions.forEach { out.writeAction(it) }
                    out.writeUTF(force)
                    out.writeUTF(donorId)
                    out.writeBoolean(video)
                }
                is Ack -> {
                    out.writeByte(5)
                    out.writeUTF(id)
                }
                is History -> {
                    out.writeByte(6)
                    out.writeUTF(id)
                    out.writeByte(kind.ordinal)
                    out.writeUTF(donor.take(Protocol.MAX_TEXT))
                    out.writeInt(amount)
                    out.writeInt(months)
                    out.writeUTF(text.take(Protocol.MAX_TEXT))
                    out.writeUTF(donorId)
                }
                is Feed -> {
                    out.writeByte(7)
                    out.writeByte(kind.ordinal)
                    out.writeUTF(name.take(Protocol.MAX_TEXT))
                    out.writeInt(value)
                    out.writeUTF(text.take(Protocol.MAX_TEXT))
                    val kept = emojis.entries.take(Protocol.MAX_EMOJIS)
                        .filter { it.key.length <= Protocol.MAX_TEXT && it.value.length <= Protocol.MAX_TEXT }
                    out.writeByte(kept.size)
                    kept.forEach { (id, url) ->
                        out.writeUTF(id)
                        out.writeUTF(url)
                    }
                }
                is Goal -> {
                    out.writeByte(11)
                    out.writeUTF(title.take(Protocol.MAX_TEXT))
                    out.writeInt(current)
                    out.writeInt(target)
                }
                ReportRequest -> out.writeByte(12)
                is Report -> {
                    out.writeByte(13)
                    out.writeUTF(text.take(Protocol.MAX_REPORT))
                }
                is ClientPrefs -> {
                    out.writeByte(8)
                    out.writeBoolean(chatInHud)
                    out.writeBoolean(quizInHud)
                }
                OpenSettings -> out.writeByte(9)
                is ServerInfo -> {
                    out.writeByte(10)
                    out.writeBoolean(quiz)
                }
            }
        }
        return bytes.toByteArray()
    }

    companion object {
        private const val MAX_ACTIONS = 100

        /** 형식이 잘못되면 null */
        fun decode(data: ByteArray): Message? = runCatching {
            val input = DataInputStream(ByteArrayInputStream(data))
            val message = when (input.readByte().toInt()) {
                1 -> Hello(input.readInt())
                2 -> OpenLogin(input.readUTF(), input.readUTF(), input.readInt(), input.readUTF())
                3 -> LoginCode(input.readUTF(), input.readUTF())
                4 -> Deliver(
                    id = input.readUTF(),
                    kind = EventKind.entries[input.readByte().toInt()],
                    donor = input.readUTF(),
                    amount = input.readInt(),
                    months = input.readInt(),
                    tier = input.readUTF(),
                    text = input.readUTF(),
                    server = input.readUTF(),
                    actions = List(input.readInt().also { require(it in 0..MAX_ACTIONS) }) { input.readAction() },
                    force = input.readUTF(),
                    donorId = input.readUTF(),
                    video = input.readBoolean(),
                )
                5 -> Ack(input.readUTF())
                6 -> History(
                    id = input.readUTF(),
                    kind = EventKind.entries[input.readByte().toInt()],
                    donor = input.readUTF(),
                    amount = input.readInt(),
                    months = input.readInt(),
                    text = input.readUTF(),
                    donorId = input.readUTF(),
                )
                7 -> Feed(
                    FeedKind.entries[input.readByte().toInt()],
                    input.readUTF(),
                    input.readInt(),
                    input.readUTF(),
                    List(input.readByte().toInt().also { require(it in 0..Protocol.MAX_EMOJIS) }) {
                        input.readUTF() to input.readUTF()
                    }.toMap(),
                )
                11 -> Goal(input.readUTF(), input.readInt(), input.readInt())
                12 -> ReportRequest
                13 -> Report(input.readUTF())
                8 -> ClientPrefs(input.readBoolean(), input.readBoolean())
                9 -> OpenSettings
                10 -> ServerInfo(input.readBoolean())
                else -> null
            }
            message.takeIf { input.available() == 0 }
        }.getOrNull()
    }
}
