package io.github.mrjimin.chzzkbridge

import java.io.DataInputStream
import java.io.DataOutputStream

sealed interface Action {
    data class Command(val command: String) : Action
    data class Chat(val text: String, val broadcast: Boolean) : Action
    data class ActionBar(val text: String) : Action
    data class Title(
        val title: String,
        val subtitle: String,
        val fadeIn: Double,
        val stay: Double,
        val fadeOut: Double,
    ) : Action
    data class Sound(val sound: String, val volume: Float, val pitch: Float) : Action
    data class Effect(val effect: String, val seconds: Int, val amplifier: Int) : Action
    data class Give(val item: String, val amount: Int) : Action
    data class Summon(val entity: String, val count: Int) : Action
}

internal fun DataOutputStream.writeAction(action: Action) {
    when (action) {
        is Action.Command -> {
            writeByte(1)
            writeUTF(action.command)
        }
        is Action.Chat -> {
            writeByte(2)
            writeUTF(action.text)
            writeBoolean(action.broadcast)
        }
        is Action.ActionBar -> {
            writeByte(3)
            writeUTF(action.text)
        }
        is Action.Title -> {
            writeByte(4)
            writeUTF(action.title)
            writeUTF(action.subtitle)
            writeDouble(action.fadeIn)
            writeDouble(action.stay)
            writeDouble(action.fadeOut)
        }
        is Action.Sound -> {
            writeByte(5)
            writeUTF(action.sound)
            writeFloat(action.volume)
            writeFloat(action.pitch)
        }
        is Action.Effect -> {
            writeByte(6)
            writeUTF(action.effect)
            writeInt(action.seconds)
            writeInt(action.amplifier)
        }
        is Action.Give -> {
            writeByte(7)
            writeUTF(action.item)
            writeInt(action.amount)
        }
        is Action.Summon -> {
            writeByte(8)
            writeUTF(action.entity)
            writeInt(action.count)
        }
    }
}

internal fun DataInputStream.readAction(): Action = when (readByte().toInt()) {
    1 -> Action.Command(readUTF())
    2 -> Action.Chat(readUTF(), readBoolean())
    3 -> Action.ActionBar(readUTF())
    4 -> Action.Title(readUTF(), readUTF(), readDouble(), readDouble(), readDouble())
    5 -> Action.Sound(readUTF(), readFloat(), readFloat())
    6 -> Action.Effect(readUTF(), readInt(), readInt())
    7 -> Action.Give(readUTF(), readInt())
    8 -> Action.Summon(readUTF(), readInt())
    else -> error("Unknown action")
}
