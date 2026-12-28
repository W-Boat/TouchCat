package io.github.wboat.touchcat

import io.github.wboat.touchcat.profiles.PetLook
import java.util.Locale

// Presets are immutable templates. Applying one never overwrites an entry in the user's library.
internal val petPresets: List<PetLook> by lazy {
    val chinese = Locale.getDefault().language == "zh"
    val looks = mutableListOf<PetLook>()
    fun look(zh: String, en: String, coat: Int, color: Int, effect: Int, vararg pieces: Int,
        eyes: Int = 0, ear: Float = 1f, tail: Float = 1f, pattern: Int = 0, trim: Int = 0) {
        val gear = MutableList(8) { 0 }
        for (piece in pieces) gear[gearBySlot.indexOfFirst { piece in it }] = piece
        val colors = gear.map { if (it == pieces.first()) color else if (it != 0) trim else 0 }
        val theme = PetStyle(gear = gear, colors = colors,
            hero = effect, heroColor = color, strength = 52, cooldownMs = 1200, eyeColor = eyes,
            earScale = ear, tailScale = tail, pattern = pattern)
        val id = "5ee40210-1a90-42e1-8cda-" + (looks.size + 1).toString().padStart(12, '0')
        looks.add(PetLook(id, if (chinese) zh else en, coat, theme))
    }
    look("夜航", "Night Flight", 0, 0x6176be, 6, 101, 161, eyes = 0xffd669)
    look("橘子汽水", "Tangerine Soda", 1, 0x31847b, 0, 112, 141, tail = 1.13f)
    look("春游", "Spring Picnic", 2, 0x619461, 4, 104, 142, 172)
    look("雪松", "Snow Pine", 7, 0x5c9cad, 3, 131, 121, eyes = 0x4391be)
    look("风筝", "Kite", 10, 0xbd4939, 0, 130, 170, ear = 1.1f)
    look("小先生", "Professor", 11, 0x3f4f65, 0, 103, 110, 140)
    look("逐浪", "Wave Rider", 12, 0x3487a6, 1, 111, 151)
    look("蜂蜜拿铁", "Honey Latte", 13, 0xd89c33, 0, 105, 150)
    look("月白", "Moonbeam", 14, 0x7d86c0, 3, 143, 160, ear = 1.12f)
    look("栗子", "Chestnut", 15, 0xba6437, 0, 100, 120)
    look("火花", "Ember", 16, 0xe56539, 2, 162, 171, tail = 1.13f)
    look("墨雨", "Ink Rain", 17, 0x376567, 5, 102, 132, eyes = 0x844c2e)
    look("午夜司仪", "Midnight Host", 0, 0x253253, 5, 106, 140, eyes = 0xf7bf52, ear = .96f, trim = 0xc43648)
    look("雾巷信使", "Fog Lane Courier", 4, 0x728751, 4, 107, 110, trim = 0x724028)
    look("潮汐领航员", "Tide Navigator", 6, 0x254c75, 1, 108, 151, eyes = 0x4f9aab, trim = 0x30699a)
    look("云游诗人", "Roving Poet", 8, 0x834979, 3, 109, 160, tail = 1.1f, trim = 0x378980)
    look("克苏鲁猫", "Cthulhu Cat", 0, 0x21848e, 3, 163, eyes = 0x8ff1cc, tail = 1.12f)
    look("喵喵虫", "Meowbug", 1, 0x91bf50, 4, 164, eyes = 0xfff8cc, ear = 1.08f)
    // Leave suit and particle colors at their individual defaults.
    look("鸣雷", "Thunderstep", 0, 0, 7, 153, eyes = 0xffd85a)
    look("余烬", "Cinder", 16, 0, 8, 154, eyes = 0xf79738)
    look("霜铃", "Frost Chime", 14, 0, 9, 155, eyes = 0x52b4cb)
    look("山岳", "Stonebound", 17, 0, 10, 156, eyes = 0xaf6227)
    look("夜幕", "Nightfall", 7, 0, 11, 157, eyes = 0xa587ea)
    look("彗尾", "Comet Trail", 13, 0, 12, 158, eyes = 0x3671aa)
    looks.toList()
}

// An exact template also owns its eye color and proportions. A custom pet keeps
// the user's body edits and local texture when taking off an outfit.
internal fun PetStyle.withoutPreset(coat: Int): PetStyle =
    if (petPresets.any { it.coat == coat && it.style == this }) PetStyle()
    else copy(gear = List(gear.size) { 0 }, colors = List(colors.size) { 0 }, hero = 0, heroColor = 0)
