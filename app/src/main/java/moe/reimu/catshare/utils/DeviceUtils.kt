package io.github.abjec125.amadeus.share.utils

import java.util.Random

object DeviceUtils {
    private val alphabet =
        "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray()

    fun deviceNameById(id: Byte): String? {
        return when (id) {
            in 10..19 -> {
                if (id.toInt() == 11) {
                    "realme"
                } else {
                    "OPPO"
                }
            }

            in 20..29 -> {
                "vivo"
            }

            in 30..39 -> {
                "Xiaomi"
            }

            in 41..45 -> {
                "OnePlus"
            }

            in 50..59 -> {
                "Meizu"
            }

            in 70..75 -> {
                "Samsung"
            }

            in 100..109 -> {
                "Lenovo"
            }

            else -> null
        }
    }

    /** 按品牌名返回小圆图标里的简称（图1 风格：mi / OPPO / vivo） */
    fun brandLabel(name: String?): String = when (name?.lowercase()) {
        "xiaomi" -> "mi"
        "oppo" -> "O"
        "realme" -> "re"
        "vivo" -> "v"
        "oneplus" -> "1+"
        "meizu" -> "M"
        "samsung" -> "S"
        "lenovo" -> "L"
        else -> "?"
    }

    /** 按品牌名返回主题色 ARGB（图1 风格：小米橙等） */
    fun brandColor(name: String?): Long = when (name?.lowercase()) {
        "xiaomi" -> 0xFFFF6900          // 小米橙
        "oppo", "realme" -> 0xFF1DB954  // OPPO 绿
        "vivo" -> 0xFF2E7DD1            // vivo 蓝
        "oneplus" -> 0xFFEB0028         // OnePlus 红
        "meizu" -> 0xFF2196F3           // Meizu 蓝
        "samsung" -> 0xFF1428A0         // Samsung 蓝
        "lenovo" -> 0xFFE2231A          // Lenovo 红
        else -> 0xFF607D8B
    }

    fun getRandomChars(len: Int): String {
        val sb = StringBuilder()
        val rand = Random()
        repeat(len) {
            sb.append(alphabet[rand.nextInt(alphabet.size)])
        }
        return sb.toString()
    }
}