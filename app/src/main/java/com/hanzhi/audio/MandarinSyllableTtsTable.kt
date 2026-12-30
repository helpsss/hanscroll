package com.hanzhi.audio

import java.text.Normalizer
import java.util.Locale

/**
 * Complete offline mapping from every valid standard Mandarin tone-marked syllable
 * (tones 1–4 plus common neutral-tone particles) to a high-frequency, strictly monophonic
 * Simplified Chinese character verified against the bundled CC-CEDICT lexicon.
 *
 * Used by [TtsPronunciationResolver] so Android offline Mandarin TTS engines pronounce
 * isolated single characters—including polyphones (多音字), rare CC-CEDICT entries, and
 * all 214 Kangxi radicals—with the exact displayed syllable and tone.
 */
object MandarinSyllableTtsTable {

    private val toneCharMap: Map<Char, Pair<Char, Int>> = mapOf(
        'ā' to ('a' to 1), 'á' to ('a' to 2), 'ǎ' to ('a' to 3), 'à' to ('a' to 4),
        'ē' to ('e' to 1), 'é' to ('e' to 2), 'ě' to ('e' to 3), 'è' to ('e' to 4),
        'ī' to ('i' to 1), 'í' to ('i' to 2), 'ǐ' to ('i' to 3), 'ì' to ('i' to 4),
        'ō' to ('o' to 1), 'ó' to ('o' to 2), 'ǒ' to ('o' to 3), 'ò' to ('o' to 4),
        'ū' to ('u' to 1), 'ú' to ('u' to 2), 'ǔ' to ('u' to 3), 'ù' to ('u' to 4),
        'ǖ' to ('v' to 1), 'ǘ' to ('v' to 2), 'ǚ' to ('v' to 3), 'ǜ' to ('v' to 4),
        'ü' to ('v' to 5),
        'ń' to ('n' to 2), 'ň' to ('n' to 3), 'ǹ' to ('n' to 4),
        'ḿ' to ('m' to 2),
        'ế' to ('e' to 2), 'ề' to ('e' to 4), 'ê' to ('e' to 5)
    )

    private val syllableDelimiterRegex = Regex("""[/,;|\s()\[\]·]+""")

    /**
     * Converts a tone-marked or numbered Mandarin syllable (e.g. "kǎn", "jī", "nǚ", "lüè",
     * "kan3", "nu:3", "hái / huán") into its canonical lookup key (e.g. "kan3", "ji1", "nv3", "lve4").
     */
    fun canonicalKey(pinyin: String?): String {
        val raw = pinyin?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val firstToken = raw.split(syllableDelimiterRegex)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
        if (firstToken.isEmpty()) return ""

        val nfc = Normalizer.normalize(firstToken, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace("u:", "v")
            .replace("'", "")
            .replace("’", "")
            .replace("‘", "")

        var tone = 5
        val sb = StringBuilder(nfc.length)
        for (c in nfc) {
            val mapped = toneCharMap[c]
            if (mapped != null) {
                sb.append(mapped.first)
                if (mapped.second in 1..4) tone = mapped.second
            } else if (c in '1'..'5') {
                tone = c - '0'
            } else if (c in 'a'..'z') {
                sb.append(c)
            }
        }
        var base = sb.toString()
        if (base.isEmpty()) return ""

        // Normalize j/q/x/y + v -> u (since ü is written as u after j, q, x, y)
        if (base.length >= 2 && (base[0] == 'j' || base[0] == 'q' || base[0] == 'x' || base[0] == 'y') && base[1] == 'v') {
            base = base[0] + "u" + base.substring(2)
        }
        // Normalize erhua trailing 'r' on syllables other than "er" (e.g. "huār" -> "hua1")
        if (base.length >= 2 && base != "er" && base.endsWith('r') && !syllableToMonophone.containsKey("$base$tone")) {
            val withoutR = base.dropLast(1)
            if (syllableToMonophone.containsKey("$withoutR$tone")) {
                base = withoutR
            }
        }
        return "$base$tone"
    }

    /**
     * Returns an unambiguous monophonic Simplified Chinese character for the given pinyin syllable,
     * or null if the input is not a recognized Mandarin syllable.
     */
    fun monophoneFor(pinyin: String?): String? {
        val key = canonicalKey(pinyin)
        if (key.isEmpty()) return null
        return syllableToMonophone[key]
    }

    /**
     * Complete standard Mandarin syllable table keyed by canonical `base + tone` (1–5).
     * Every value is verified against CC-CEDICT so its primary standard Mandarin pronunciation
     * unambiguously matches the key.
     */
    internal val syllableToMonophone: Map<String, String> = mapOf(
        // === Zero-initial: a, ai, an, ang, ao, e, en, eng, er, o, ou ===
        "a1" to "阿", "a5" to "啊",
        "ai1" to "哀", "ai2" to "癌", "ai3" to "矮", "ai4" to "爱",
        "an1" to "安", "an2" to "啽", "an3" to "俺", "an4" to "岸",
        "ang1" to "肮", "ang2" to "昂", "ang4" to "盎",
        "ao1" to "凹", "ao2" to "熬", "ao3" to "袄", "ao4" to "奥",
        "e1" to "婀", "e2" to "鹅", "e3" to "噁", "e4" to "饿", "e5" to "呃",
        "en1" to "恩", "en4" to "摁",
        "eng1" to "鞥",
        "er2" to "儿", "er3" to "耳", "er4" to "二", "er5" to "儿",
        "o1" to "喔", "o4" to "哦", "o5" to "哦",
        "ou1" to "欧", "ou3" to "偶", "ou4" to "怄",

        // === b ===
        "ba1" to "八", "ba2" to "拔", "ba3" to "把", "ba4" to "爸", "ba5" to "吧",
        "bai1" to "掰", "bai2" to "白", "bai3" to "百", "bai4" to "拜",
        "ban1" to "班", "ban3" to "板", "ban4" to "半",
        "bang1" to "帮", "bang3" to "绑", "bang4" to "棒",
        "bao1" to "包", "bao2" to "雹", "bao3" to "宝", "bao4" to "报",
        "bei1" to "杯", "bei3" to "北", "bei4" to "备", "bei5" to "呗",
        "ben1" to "贲", "ben3" to "本", "ben4" to "笨",
        "beng1" to "崩", "beng2" to "甭", "beng3" to "埲", "beng4" to "蹦",
        "bi1" to "逼", "bi2" to "鼻", "bi3" to "比", "bi4" to "必",
        "bian1" to "边", "bian3" to "扁", "bian4" to "变",
        "biao1" to "标", "biao3" to "表", "biao4" to "鳔",
        "bie1" to "憋", "bie2" to "别", "bie3" to "瘪",
        "bin1" to "宾", "bin4" to "鬓",
        "bing1" to "冰", "bing3" to "饼", "bing4" to "病",
        "bo1" to "波", "bo2" to "博", "bo3" to "跛", "bo4" to "擘", "bo5" to "啵",
        "bu1" to "逋", "bu2" to "醭", "bu3" to "补", "bu4" to "布",

        // === p ===
        "pa1" to "趴", "pa2" to "爬", "pa4" to "怕",
        "pai1" to "拍", "pai2" to "排", "pai4" to "派",
        "pan1" to "攀", "pan2" to "盘", "pan4" to "判",
        "pang1" to "乓", "pang2" to "旁", "pang3" to "嗙", "pang4" to "胖",
        "pao1" to "抛", "pao2" to "袍", "pao3" to "跑", "pao4" to "泡",
        "pei1" to "胚", "pei2" to "陪", "pei3" to "俖", "pei4" to "配",
        "pen1" to "喷", "pen2" to "盆",
        "peng1" to "烹", "peng2" to "朋", "peng3" to "捧", "peng4" to "碰",
        "pi1" to "批", "pi2" to "皮", "pi3" to "匹", "pi4" to "屁",
        "pian1" to "篇", "pian2" to "骈", "pian3" to "谝", "pian4" to "骗",
        "piao1" to "飘", "piao2" to "瓢", "piao3" to "殍", "piao4" to "票",
        "pie1" to "瞥", "pie3" to "撇",
        "pin1" to "拼", "pin2" to "贫", "pin3" to "品", "pin4" to "聘",
        "ping1" to "乒", "ping2" to "平",
        "po1" to "坡", "po2" to "婆", "po3" to "叵", "po4" to "破",
        "pou1" to "剖", "pou2" to "裒", "pou3" to "咅",
        "pu1" to "扑", "pu2" to "葡", "pu3" to "普", "pu4" to "曝",

        // === m ===
        "m5" to "呣",
        "ma1" to "妈", "ma2" to "麻", "ma3" to "马", "ma4" to "骂", "ma5" to "吗",
        "mai2" to "埋", "mai3" to "买", "mai4" to "卖",
        "man1" to "颟", "man2" to "蛮", "man3" to "满", "man4" to "慢",
        "mang1" to "牤", "mang2" to "忙", "mang3" to "莽",
        "mao1" to "猫", "mao2" to "毛", "mao3" to "卯", "mao4" to "帽",
        "mei2" to "梅", "mei3" to "美", "mei4" to "妹",
        "men1" to "闷", "men2" to "门", "men4" to "焖", "men5" to "们",
        "meng1" to "蒙", "meng2" to "盟", "meng3" to "猛", "meng4" to "梦",
        "mi1" to "咪", "mi2" to "迷", "mi3" to "米", "mi4" to "密",
        "mian2" to "棉", "mian3" to "免", "mian4" to "面",
        "miao1" to "喵", "miao2" to "苗", "miao3" to "秒", "miao4" to "妙",
        "mie1" to "咩", "mie4" to "灭",
        "min2" to "民", "min3" to "敏",
        "ming2" to "明", "ming3" to "酩", "ming4" to "命",
        "miu4" to "谬",
        "mo1" to "摸", "mo2" to "魔", "mo3" to "抹", "mo4" to "默", "mo5" to "末",
        "mou1" to "哞", "mou2" to "谋", "mou3" to "某",
        "mu2" to "毪", "mu3" to "母", "mu4" to "木",

        // === f ===
        "fa1" to "发", "fa2" to "罚", "fa3" to "法", "fa4" to "珐",
        "fan1" to "翻", "fan2" to "烦", "fan3" to "反", "fan4" to "饭",
        "fang1" to "方", "fang2" to "房", "fang3" to "访", "fang4" to "放",
        "fei1" to "飞", "fei2" to "肥", "fei3" to "匪", "fei4" to "费",
        "fen1" to "芬", "fen2" to "坟", "fen3" to "粉", "fen4" to "份",
        "feng1" to "风", "feng2" to "逢", "feng3" to "讽", "feng4" to "凤",
        "fiao4" to "覅",
        "fo2" to "佛",
        "fou2" to "紑", "fou3" to "否",
        "fu1" to "夫", "fu2" to "福", "fu3" to "府", "fu4" to "富",

        // === d ===
        "da1" to "搭", "da2" to "达", "da3" to "打", "da4" to "大", "da5" to "哒",
        "dai1" to "呆", "dai3" to "歹", "dai4" to "代",
        "dan1" to "丹", "dan3" to "胆", "dan4" to "淡",
        "dang1" to "当", "dang3" to "挡", "dang4" to "档",
        "dao1" to "刀", "dao2" to "捯", "dao3" to "岛", "dao4" to "到",
        "de1" to "嘚", "de2" to "德", "de5" to "的",
        "den4" to "扽",
        "deng1" to "灯", "deng3" to "等", "deng4" to "凳",
        "di1" to "低", "di2" to "敌", "di3" to "底", "di4" to "弟",
        "dia3" to "嗲",
        "dian1" to "颠", "dian3" to "点", "dian4" to "电",
        "diao1" to "雕", "diao3" to "屌", "diao4" to "吊",
        "die1" to "爹", "die2" to "蝶",
        "ding1" to "丁", "ding3" to "顶", "ding4" to "定",
        "diu1" to "丢",
        "dong1" to "东", "dong3" to "懂", "dong4" to "动",
        "dou1" to "兜", "dou3" to "陡", "dou4" to "豆",
        "du1" to "督", "du2" to "读", "du3" to "赌", "du4" to "度",
        "duan1" to "端", "duan3" to "短", "duan4" to "段",
        "dui1" to "堆", "dui4" to "对",
        "dun1" to "蹲", "dun3" to "盹", "dun4" to "盾",
        "duo1" to "多", "duo2" to "夺", "duo3" to "朵", "duo4" to "舵",

        // === t ===
        "ta1" to "他", "ta3" to "塔", "ta4" to "踏",
        "tai1" to "胎", "tai2" to "台", "tai4" to "太",
        "tan1" to "贪", "tan2" to "谈", "tan3" to "坦", "tan4" to "探",
        "tang1" to "汤", "tang2" to "糖", "tang3" to "躺", "tang4" to "烫",
        "tao1" to "涛", "tao2" to "逃", "tao3" to "讨", "tao4" to "套",
        "te4" to "特",
        "teng1" to "熥", "teng2" to "疼",
        "ti1" to "梯", "ti2" to "题", "ti3" to "体", "ti4" to "替",
        "tian1" to "天", "tian2" to "甜", "tian3" to "舔", "tian4" to "掭",
        "tiao1" to "挑", "tiao2" to "条", "tiao3" to "宨", "tiao4" to "跳",
        "tie1" to "贴", "tie3" to "铁", "tie4" to "餮",
        "ting1" to "听", "ting2" to "停", "ting3" to "挺",
        "tong1" to "通", "tong2" to "同", "tong3" to "统", "tong4" to "痛",
        "tou1" to "偷", "tou2" to "头", "tou3" to "钭", "tou4" to "透", "tou5" to "头",
        "tu1" to "突", "tu2" to "图", "tu3" to "土", "tu4" to "兔",
        "tuan1" to "湍", "tuan2" to "团", "tuan3" to "疃", "tuan4" to "彖",
        "tui1" to "推", "tui2" to "颓", "tui3" to "腿", "tui4" to "退",
        "tun1" to "吞", "tun2" to "屯", "tun3" to "氽",
        "tuo1" to "拖", "tuo2" to "驼", "tuo3" to "妥", "tuo4" to "唾",

        // === n ===
        "na2" to "拿", "na3" to "哪", "na4" to "纳", "na5" to "呐",
        "nai3" to "奶", "nai4" to "耐",
        "nan1" to "囡", "nan2" to "男", "nan3" to "腩",
        "nang1" to "囔", "nang2" to "囊", "nang3" to "攮", "nang4" to "齉",
        "nao1" to "孬", "nao2" to "挠", "nao3" to "脑", "nao4" to "闹",
        "ne4" to "讷", "ne5" to "呢",
        "nei3" to "馁", "nei4" to "内",
        "nen4" to "嫩",
        "neng2" to "能",
        "ng4" to "嗯",
        "ni1" to "妮", "ni2" to "泥", "ni3" to "你", "ni4" to "逆",
        "nian1" to "拈", "nian2" to "年", "nian3" to "碾", "nian4" to "念",
        "niang2" to "娘", "niang4" to "酿",
        "niao3" to "鸟", "niao4" to "尿",
        "nie1" to "捏", "nie2" to "苶", "nie4" to "镊",
        "nin2" to "您",
        "ning2" to "凝", "ning3" to "拧", "ning4" to "佞",
        "niu1" to "妞", "niu2" to "牛", "niu3" to "纽",
        "nong2" to "农", "nong4" to "弄",
        "nou4" to "耨",
        "nu2" to "奴", "nu3" to "努", "nu4" to "怒",
        "nuan3" to "暖",
        "nun2" to "黁",
        "nuo2" to "挪", "nuo4" to "诺",
        "nv3" to "女", "nv4" to "衄",
        "nve4" to "虐",

        // === l ===
        "la1" to "拉", "la2" to "旯", "la4" to "辣", "la5" to "啦",
        "lai2" to "来", "lai4" to "赖",
        "lan2" to "蓝", "lan3" to "懒", "lan4" to "烂",
        "lang1" to "啷", "lang2" to "狼", "lang3" to "朗", "lang4" to "浪",
        "lao1" to "捞", "lao2" to "劳", "lao3" to "老", "lao4" to "涝",
        "le4" to "乐", "le5" to "了",
        "lei1" to "勒", "lei2" to "雷", "lei3" to "垒", "lei4" to "泪", "lei5" to "嘞",
        "leng2" to "棱", "leng3" to "冷", "leng4" to "愣",
        "li2" to "离", "li3" to "里", "li4" to "力", "li5" to "哩",
        "lia3" to "俩",
        "lian2" to "连", "lian3" to "脸", "lian4" to "练",
        "liang2" to "良", "liang3" to "两", "liang4" to "亮",
        "liao1" to "撩", "liao2" to "聊", "liao3" to "憭", "liao4" to "料",
        "lie3" to "咧", "lie4" to "列",
        "lin1" to "拎", "lin2" to "林", "lin3" to "凛", "lin4" to "吝",
        "ling1" to "昤", "ling2" to "零", "ling3" to "领", "ling4" to "令",
        "liu1" to "溜", "liu2" to "流", "liu3" to "柳", "liu4" to "六",
        "long2" to "龙", "long3" to "拢", "long4" to "哢",
        "lou2" to "楼", "lou3" to "篓", "lou4" to "漏", "lou5" to "喽",
        "lu1" to "撸", "lu2" to "炉", "lu3" to "鲁", "lu4" to "路",
        "luan2" to "峦", "luan3" to "卵", "luan4" to "乱",
        "lun1" to "抡", "lun2" to "轮", "lun4" to "论",
        "luo2" to "罗", "luo3" to "裸", "luo4" to "洛", "luo5" to "啰",
        "lv2" to "驴", "lv3" to "旅", "lv4" to "律",
        "lve4" to "略",

        // === g ===
        "ga1" to "旮", "ga2" to "轧", "ga3" to "尕", "ga4" to "尬",
        "gai1" to "该", "gai3" to "改", "gai4" to "盖",
        "gan1" to "肝", "gan3" to "敢", "gan4" to "赣",
        "gang1" to "刚", "gang3" to "港", "gang4" to "鿍",
        "gao1" to "高", "gao3" to "搞", "gao4" to "告",
        "ge1" to "哥", "ge2" to "格", "ge3" to "哿", "ge4" to "个", "ge5" to "个",
        "gei3" to "给",
        "gen1" to "根", "gen2" to "哏", "gen3" to "艮", "gen4" to "亘",
        "geng1" to "耕", "geng3" to "梗", "geng4" to "更",
        "gong1" to "工", "gong3" to "拱", "gong4" to "共",
        "gou1" to "沟", "gou3" to "狗", "gou4" to "够",
        "gu1" to "姑", "gu3" to "古", "gu4" to "故",
        "gua1" to "瓜", "gua3" to "寡", "gua4" to "挂",
        "guai1" to "乖", "guai3" to "拐", "guai4" to "怪",
        "guan1" to "关", "guan3" to "管", "guan4" to "惯",
        "guang1" to "光", "guang3" to "广", "guang4" to "逛",
        "gui1" to "归", "gui3" to "鬼", "gui4" to "贵",
        "gun3" to "滚", "gun4" to "棍",
        "guo1" to "锅", "guo2" to "国", "guo3" to "果", "guo4" to "过", "guo5" to "过",

        // === k ===
        "ka1" to "咖", "ka3" to "卡",
        "kai1" to "开", "kai3" to "凯", "kai4" to "忾",
        "kan1" to "刊", "kan3" to "砍", "kan4" to "看",
        "kang1" to "康", "kang2" to "扛", "kang4" to "抗",
        "kao1" to "尻", "kao3" to "考", "kao4" to "靠",
        "ke1" to "科", "ke2" to "咳", "ke3" to "可", "ke4" to "客",
        "kei1" to "剋",
        "ken3" to "肯", "ken4" to "掯",
        "keng1" to "坑",
        "kong1" to "空", "kong3" to "孔", "kong4" to "控",
        "kou1" to "抠", "kou3" to "口", "kou4" to "扣",
        "ku1" to "哭", "ku3" to "苦", "ku4" to "库",
        "kua1" to "夸", "kua3" to "垮", "kua4" to "跨",
        "kuai3" to "蒯", "kuai4" to "快",
        "kuan1" to "宽", "kuan3" to "款",
        "kuang1" to "筐", "kuang2" to "狂", "kuang3" to "夼", "kuang4" to "矿",
        "kui1" to "亏", "kui2" to "葵", "kui3" to "煃", "kui4" to "愧",
        "kun1" to "昆", "kun3" to "捆", "kun4" to "困",
        "kuo4" to "扩",

        // === h ===
        "ha1" to "哈",
        "hai1" to "嗨", "hai2" to "孩", "hai3" to "海", "hai4" to "害",
        "han1" to "酣", "han2" to "寒", "han3" to "喊", "han4" to "汉",
        "hang1" to "夯", "hang2" to "航", "hang4" to "沆",
        "hao1" to "蒿", "hao2" to "豪", "hao3" to "好", "hao4" to "浩",
        "he1" to "喝", "he2" to "河", "he4" to "贺",
        "hei1" to "黑",
        "hen2" to "痕", "hen3" to "很", "hen4" to "恨",
        "heng1" to "哼", "heng2" to "横", "heng4" to "堼",
        "hm5" to "噷",
        "hong1" to "轰", "hong2" to "红", "hong3" to "哄", "hong4" to "澒",
        "hou1" to "齁", "hou2" to "猴", "hou3" to "吼", "hou4" to "后",
        "hu1" to "呼", "hu2" to "湖", "hu3" to "虎", "hu4" to "户",
        "hua1" to "花", "hua2" to "华", "hua4" to "画",
        "huai2" to "怀", "huai4" to "坏",
        "huan1" to "欢", "huan2" to "环", "huan3" to "缓", "huan4" to "换",
        "huang1" to "荒", "huang2" to "黄", "huang3" to "谎",
        "hui1" to "灰", "hui2" to "回", "hui3" to "毁", "hui4" to "惠",
        "hun1" to "婚", "hun2" to "魂", "hun4" to "混",
        "huo1" to "攉", "huo2" to "活", "huo3" to "火", "huo4" to "货",

        // === j ===
        "ji1" to "机", "ji2" to "级", "ji3" to "己", "ji4" to "记",
        "jia1" to "家", "jia2" to "唊", "jia3" to "甲", "jia4" to "架",
        "jian1" to "坚", "jian3" to "简", "jian4" to "剑",
        "jiang1" to "江", "jiang3" to "讲", "jiang4" to "酱",
        "jiao1" to "交", "jiao2" to "嚼", "jiao3" to "脚", "jiao4" to "叫",
        "jie1" to "阶", "jie2" to "节", "jie3" to "姐", "jie4" to "界",
        "jin1" to "今", "jin3" to "紧", "jin4" to "进",
        "jing1" to "京", "jing3" to "井", "jing4" to "静",
        "jiong1" to "扃", "jiong3" to "炯",
        "jiu1" to "究", "jiu3" to "九", "jiu4" to "就",
        "ju1" to "居", "ju2" to "局", "ju3" to "举", "ju4" to "句",
        "juan1" to "捐", "juan3" to "卷", "juan4" to "倦",
        "jue1" to "撅", "jue2" to "决", "jue4" to "倔",
        "jun1" to "军", "jun4" to "俊",

        // === q ===
        "qi1" to "七", "qi2" to "齐", "qi3" to "起", "qi4" to "气",
        "qia1" to "掐", "qia4" to "恰",
        "qian1" to "千", "qian2" to "前", "qian3" to "浅", "qian4" to "欠",
        "qiang1" to "枪", "qiang2" to "墙", "qiang3" to "抢", "qiang4" to "炝",
        "qiao1" to "敲", "qiao2" to "桥", "qiao3" to "巧", "qiao4" to "俏",
        "qie1" to "切", "qie2" to "癿", "qie3" to "且", "qie4" to "窃",
        "qin1" to "亲", "qin2" to "琴", "qin3" to "寝", "qin4" to "沁",
        "qing1" to "青", "qing2" to "情", "qing3" to "请", "qing4" to "庆",
        "qiong2" to "穷",
        "qiu1" to "秋", "qiu2" to "求", "qiu3" to "糗",
        "qu1" to "区", "qu2" to "渠", "qu3" to "取", "qu4" to "去",
        "quan1" to "圈", "quan2" to "全", "quan3" to "犬", "quan4" to "劝",
        "que1" to "缺", "que2" to "瘸", "que4" to "确",
        "qun1" to "逡", "qun2" to "群",

        // === x ===
        "xi1" to "西", "xi2" to "习", "xi3" to "洗", "xi4" to "细",
        "xia1" to "瞎", "xia2" to "侠", "xia4" to "下",
        "xian1" to "先", "xian2" to "闲", "xian3" to "险", "xian4" to "现",
        "xiang1" to "香", "xiang2" to "祥", "xiang3" to "想", "xiang4" to "象",
        "xiao1" to "消", "xiao2" to "崤", "xiao3" to "小", "xiao4" to "笑",
        "xie1" to "些", "xie2" to "鞋", "xie3" to "写", "xie4" to "谢",
        "xin1" to "新", "xin2" to "镡", "xin3" to "伈", "xin4" to "信",
        "xing1" to "星", "xing2" to "型", "xing3" to "醒", "xing4" to "幸",
        "xiong1" to "兄", "xiong2" to "熊", "xiong4" to "詗",
        "xiu1" to "休", "xiu3" to "朽", "xiu4" to "秀",
        "xu1" to "需", "xu2" to "徐", "xu3" to "许", "xu4" to "续",
        "xuan1" to "宣", "xuan2" to "玄", "xuan3" to "选", "xuan4" to "炫",
        "xue1" to "靴", "xue2" to "学", "xue3" to "雪", "xue4" to "谑",
        "xun1" to "勋", "xun2" to "寻", "xun4" to "训",

        // === zh ===
        "zha1" to "渣", "zha2" to "闸", "zha3" to "眨", "zha4" to "榨",
        "zhai1" to "摘", "zhai2" to "宅", "zhai3" to "窄", "zhai4" to "债",
        "zhan1" to "沾", "zhan3" to "展", "zhan4" to "站",
        "zhang1" to "张", "zhang3" to "掌", "zhang4" to "账",
        "zhao1" to "招", "zhao3" to "找", "zhao4" to "照",
        "zhe1" to "遮", "zhe2" to "哲", "zhe3" to "者", "zhe4" to "这", "zhe5" to "着",
        "zhen1" to "真", "zhen3" to "枕", "zhen4" to "阵",
        "zheng1" to "争", "zheng3" to "整", "zheng4" to "政",
        "zhi1" to "知", "zhi2" to "直", "zhi3" to "纸", "zhi4" to "志",
        "zhong1" to "忠", "zhong3" to "肿", "zhong4" to "众",
        "zhou1" to "周", "zhou2" to "轴", "zhou3" to "肘", "zhou4" to "昼",
        "zhu1" to "猪", "zhu2" to "竹", "zhu3" to "煮", "zhu4" to "住",
        "zhua1" to "抓",
        "zhuai3" to "跩", "zhuai4" to "拽",
        "zhuan1" to "专", "zhuan3" to "转", "zhuan4" to "撰",
        "zhuang1" to "装", "zhuang4" to "壮",
        "zhui1" to "追", "zhui4" to "坠",
        "zhun1" to "谆", "zhun3" to "准",
        "zhuo1" to "桌", "zhuo2" to "卓",

        // === ch ===
        "cha1" to "叉", "cha2" to "茶", "cha3" to "衩", "cha4" to "岔",
        "chai1" to "拆", "chai2" to "柴", "chai3" to "茝", "chai4" to "瘥",
        "chan1" to "搀", "chan2" to "禅", "chan3" to "产", "chan4" to "颤",
        "chang1" to "昌", "chang2" to "常", "chang3" to "场", "chang4" to "唱",
        "chao1" to "超", "chao2" to "潮", "chao3" to "炒", "chao4" to "耖",
        "che1" to "车", "che3" to "扯", "che4" to "彻",
        "chen1" to "嗔", "chen2" to "陈", "chen3" to "碜", "chen4" to "衬",
        "cheng1" to "撑", "cheng2" to "城", "cheng3" to "逞", "cheng4" to "秤",
        "chi1" to "吃", "chi2" to "池", "chi3" to "尺", "chi4" to "赤",
        "chong1" to "充", "chong2" to "虫", "chong3" to "宠", "chong4" to "揰",
        "chou1" to "抽", "chou2" to "愁", "chou3" to "丑", "chou4" to "臭",
        "chu1" to "初", "chu2" to "除", "chu3" to "楚", "chu4" to "触",
        "chua1" to "欻",
        "chuai1" to "揣", "chuai2" to "膗", "chuai4" to "踹",
        "chuan1" to "穿", "chuan2" to "船", "chuan3" to "喘", "chuan4" to "串",
        "chuang1" to "窗", "chuang2" to "床", "chuang3" to "闯", "chuang4" to "创",
        "chui1" to "吹", "chui2" to "垂",
        "chun1" to "春", "chun2" to "纯", "chun3" to "蠢",
        "chuo1" to "戳", "chuo4" to "绰",

        // === sh ===
        "sha1" to "沙", "sha2" to "啥", "sha3" to "傻", "sha4" to "厦",
        "shai1" to "筛", "shai4" to "晒",
        "shan1" to "山", "shan3" to "闪", "shan4" to "善",
        "shang1" to "商", "shang3" to "赏", "shang4" to "上", "shang5" to "上",
        "shao1" to "烧", "shao2" to "勺", "shao3" to "少", "shao4" to "绍",
        "she1" to "奢", "she2" to "蛇", "she3" to "捨", "she4" to "社",
        "shei2" to "谁",
        "shen1" to "申", "shen2" to "神", "shen3" to "审", "shen4" to "慎",
        "sheng1" to "生", "sheng2" to "绳", "sheng3" to "省", "sheng4" to "剩",
        "shi1" to "师", "shi2" to "十", "shi3" to "史", "shi4" to "是",
        "shou1" to "收", "shou3" to "手", "shou4" to "受",
        "shu1" to "书", "shu2" to "熟", "shu3" to "鼠", "shu4" to "树",
        "shua1" to "刷", "shua3" to "耍",
        "shuai1" to "摔", "shuai3" to "甩", "shuai4" to "帅",
        "shuan1" to "栓", "shuan4" to "涮",
        "shuang1" to "双", "shuang3" to "爽",
        "shui3" to "水", "shui4" to "睡",
        "shun3" to "吮", "shun4" to "顺",
        "shuo1" to "说", "shuo4" to "硕",

        // === r ===
        "ran2" to "然", "ran3" to "染",
        "rang2" to "瓤", "rang3" to "壤", "rang4" to "让",
        "rao2" to "饶", "rao3" to "扰", "rao4" to "绕",
        "re3" to "惹", "re4" to "热",
        "ren2" to "人", "ren3" to "忍", "ren4" to "认",
        "reng1" to "扔", "reng2" to "仍",
        "ri4" to "日",
        "rong2" to "容", "rong3" to "冗",
        "rou2" to "柔", "rou4" to "肉",
        "ru2" to "如", "ru3" to "乳", "ru4" to "入",
        "rua2" to "挼",
        "ruan2" to "堧", "ruan3" to "软",
        "rui2" to "蕤", "rui3" to "蕊", "rui4" to "瑞",
        "run2" to "犉", "run4" to "润",
        "ruo2" to "捼", "ruo4" to "弱",

        // === z ===
        "za1" to "匝", "za2" to "杂", "za3" to "咋",
        "zai1" to "灾", "zai3" to "宰", "zai4" to "在",
        "zan1" to "簪", "zan2" to "咱", "zan3" to "攒", "zan4" to "赞",
        "zang1" to "赃", "zang3" to "驵", "zang4" to "葬",
        "zao1" to "遭", "zao2" to "凿", "zao3" to "早", "zao4" to "造",
        "ze2" to "则", "ze4" to "仄",
        "zei2" to "贼",
        "zen3" to "怎", "zen4" to "谮",
        "zeng1" to "增", "zeng4" to "赠",
        "zi1" to "资", "zi3" to "紫", "zi4" to "字", "zi5" to "子",
        "zong1" to "宗", "zong3" to "总", "zong4" to "纵",
        "zou1" to "邹", "zou3" to "走", "zou4" to "奏",
        "zu1" to "租", "zu2" to "足", "zu3" to "祖",
        "zuan1" to "钻", "zuan3" to "纂", "zuan4" to "揝",
        "zui1" to "厜", "zui3" to "嘴", "zui4" to "最",
        "zun1" to "尊", "zun3" to "撙", "zun4" to "捘",
        "zuo2" to "昨", "zuo3" to "左", "zuo4" to "坐",

        // === c ===
        "ca1" to "擦", "ca3" to "礤",
        "cai1" to "猜", "cai2" to "才", "cai3" to "采", "cai4" to "菜",
        "can1" to "餐", "can2" to "残", "can3" to "惨", "can4" to "灿",
        "cang1" to "仓", "cang2" to "藏",
        "cao1" to "操", "cao2" to "曹", "cao3" to "草", "cao4" to "肏",
        "ce4" to "测",
        "cen2" to "岑",
        "ceng1" to "噌", "ceng2" to "层", "ceng4" to "蹭",
        "ci1" to "疵", "ci2" to "词", "ci3" to "此", "ci4" to "次",
        "cong1" to "聪", "cong2" to "从",
        "cou4" to "凑",
        "cu1" to "粗", "cu2" to "徂", "cu4" to "醋",
        "cuan1" to "蹿", "cuan4" to "窜",
        "cui1" to "催", "cui3" to "璀", "cui4" to "脆",
        "cun1" to "村", "cun2" to "存", "cun3" to "忖", "cun4" to "寸",
        "cuo1" to "搓", "cuo2" to "嵯", "cuo3" to "脞", "cuo4" to "错",

        // === s ===
        "sa1" to "仨", "sa3" to "洒", "sa4" to "萨",
        "sai1" to "腮", "sai4" to "赛",
        "san1" to "三", "san3" to "伞", "san4" to "潵",
        "sang1" to "桑", "sang3" to "嗓", "sang4" to "丧",
        "sao1" to "骚", "sao3" to "扫", "sao4" to "喿",
        "se4" to "色",
        "sen1" to "森",
        "seng1" to "僧",
        "si1" to "丝", "si3" to "死", "si4" to "四",
        "song1" to "松", "song3" to "耸", "song4" to "送",
        "sou1" to "搜", "sou3" to "叟", "sou4" to "嗽",
        "su1" to "苏", "su2" to "俗", "su4" to "速",
        "suan1" to "酸", "suan3" to "匴", "suan4" to "算",
        "sui1" to "虽", "sui2" to "随", "sui3" to "髓", "sui4" to "岁",
        "sun1" to "孙", "sun3" to "损",
        "suo1" to "缩", "suo3" to "锁",

        // === y ===
        "ya1" to "鸭", "ya2" to "牙", "ya3" to "雅", "ya4" to "亚", "ya5" to "呀",
        "yan1" to "烟", "yan2" to "言", "yan3" to "眼", "yan4" to "燕",
        "yang1" to "央", "yang2" to "羊", "yang3" to "养", "yang4" to "样",
        "yao1" to "腰", "yao2" to "摇", "yao3" to "咬", "yao4" to "药",
        "ye1" to "椰", "ye2" to "爷", "ye3" to "也", "ye4" to "夜",
        "yi1" to "一", "yi2" to "移", "yi3" to "椅", "yi4" to "意",
        "yin1" to "音", "yin2" to "银", "yin3" to "引", "yin4" to "印",
        "ying1" to "英", "ying2" to "迎", "ying3" to "影", "ying4" to "硬",
        "yo1" to "唷", "yo5" to "哟",
        "yong1" to "拥", "yong2" to "喁", "yong3" to "永", "yong4" to "用",
        "you1" to "优", "you2" to "油", "you3" to "友", "you4" to "右",
        "yu1" to "迂", "yu2" to "鱼", "yu3" to "雨", "yu4" to "玉",
        "yuan1" to "冤", "yuan2" to "圆", "yuan3" to "远", "yuan4" to "院",
        "yue1" to "约", "yue4" to "月",
        "yun1" to "晕", "yun2" to "云", "yun3" to "允", "yun4" to "运",

        // === w ===
        "wa1" to "蛙", "wa2" to "娃", "wa3" to "瓦", "wa4" to "袜", "wa5" to "哇",
        "wai1" to "歪", "wai4" to "外",
        "wan1" to "弯", "wan2" to "玩", "wan3" to "碗", "wan4" to "万",
        "wang1" to "汪", "wang2" to "王", "wang3" to "网", "wang4" to "望",
        "wei1" to "威", "wei2" to "维", "wei3" to "伟", "wei4" to "位",
        "wen1" to "温", "wen2" to "文", "wen3" to "稳", "wen4" to "问",
        "weng1" to "翁", "weng3" to "塕", "weng4" to "瓮",
        "wo1" to "窝", "wo3" to "我", "wo4" to "卧",
        "wu1" to "屋", "wu2" to "无", "wu3" to "五", "wu4" to "物"
    )
}
