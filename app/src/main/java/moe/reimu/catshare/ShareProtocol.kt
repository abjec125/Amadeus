package moe.reimu.catshare

/**
 * 互传联盟协议版本号。
 *
 * 合并进 Amadeus 后 BuildConfig.VERSION_CODE 变成了模块的 397，
 * 但互传联盟协议要求固定为 7（对齐原版 CatShare v1.6），
 * 小米互传等按此版本号选择协议分支，写成 397 会被判定不兼容 → WS 握手失败。
 * 因此这里用独立常量，不再依赖 BuildConfig.VERSION_CODE。
 */
object ShareProtocol {
    const val VERSION_CODE = 7
}
