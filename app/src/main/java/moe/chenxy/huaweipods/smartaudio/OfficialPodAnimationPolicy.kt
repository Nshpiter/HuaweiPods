package moe.chenxy.huaweipods.smartaudio

/** 根据智慧音频 config_nearby_third_party.json 的 isTransparent 字段选择视频格式。 */
internal object OfficialPodAnimationPolicy {
    private val transparentModels = setOf(
        "000149", "00013F", "000131", "000141", "00014B", "00014D", "000153", "000151",
        "000155", "000157", "00015D", "000161", "000163", "00016D", "000167", "00016B",
        "000174", "000173", "000175",
    )
    private val opaqueModels = setOf(
        "000027", "000129", "00012F", "000135", "000139", "00014F", "00012A", "00012B",
        "000147", "00013D", "000145", "00003C", "00015B", "000169",
    )

    fun isTransparent(modelId: String): Boolean? = when (modelId) {
        in transparentModels -> true
        in opaqueModels -> false
        else -> null
    }
}
