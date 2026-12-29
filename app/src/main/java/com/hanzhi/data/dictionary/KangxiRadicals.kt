package com.hanzhi.data.dictionary

import androidx.compose.runtime.Immutable

@Immutable
data class KangxiRadical(
    val number: Int,
    val character: String,
    val variants: String,
    val pinyin: String,
    val meaning: String,
    val strokes: Int,
    val examples: String
) {
    /**
     * Canonical Unicode Kangxi Radical codepoint (U+2F00..U+2FD5).
     * Distinct from standard CJK Unified Ideographs so installing the 214 Radicals deck
     * never collides with HSK 1–7 vocabulary cards, while NFKC normalization converts it
     * directly back to the standard CJK character for TTS pronunciation and search.
     */
    val unicodeRadical: String
        get() = Char(0x2F00 + number - 1).toString()
}

/**
 * Complete catalog of all 214 traditional Kangxi radicals (康熙部首),
 * ordered 1..214 by stroke count with Mandarin pinyin, English meaning,
 * common positional/simplified variants, and everyday Simplified Chinese examples.
 */
object KangxiRadicals {
    val all: List<KangxiRadical> = listOf(
        // 1 stroke (1–6)
        KangxiRadical(1, "一", "", "yī", "one", 1, "三、上、下、天"),
        KangxiRadical(2, "丨", "", "gǔn", "line, vertical stroke", 1, "中、丰、串"),
        KangxiRadical(3, "丶", "", "zhǔ", "dot", 1, "主、义、丸"),
        KangxiRadical(4, "丿", "", "piě", "slash, left-falling stroke", 1, "久、么、乘"),
        KangxiRadical(5, "乙", "乚, 乛", "yǐ", "second, bent stroke", 1, "九、也、乱"),
        KangxiRadical(6, "亅", "", "jué", "hook", 1, "了、事、争"),

        // 2 strokes (7–29)
        KangxiRadical(7, "二", "", "èr", "two", 2, "五、些、亚"),
        KangxiRadical(8, "亠", "", "tóu", "lid, top cover", 2, "京、交、亮"),
        KangxiRadical(9, "人", "亻", "rén", "person, human", 2, "他、你、们、休"),
        KangxiRadical(10, "儿", "", "ér", "legs, son", 2, "先、光、元、兄"),
        KangxiRadical(11, "入", "", "rù", "enter", 2, "内、全、两"),
        KangxiRadical(12, "八", "丷", "bā", "eight, divide", 2, "公、六、共、关"),
        KangxiRadical(13, "冂", "", "jiōng", "wide, open border", 2, "同、周、网"),
        KangxiRadical(14, "冖", "", "mì", "cover, crown", 2, "写、军、冠"),
        KangxiRadical(15, "冫", "", "bīng", "ice", 2, "冷、冬、冰、准"),
        KangxiRadical(16, "几", "", "jī", "small table, bench", 2, "风、凡、凤"),
        KangxiRadical(17, "凵", "", "kǎn", "open box, receptacle", 2, "出、画、凶"),
        KangxiRadical(18, "刀", "刂", "dāo", "knife, blade", 2, "分、切、到、别"),
        KangxiRadical(19, "力", "", "lì", "power, strength", 2, "动、办、加、努"),
        KangxiRadical(20, "勹", "", "bāo", "wrap, embrace", 2, "包、句、匀"),
        KangxiRadical(21, "匕", "", "bǐ", "spoon, ladle", 2, "北、化、匙"),
        KangxiRadical(22, "匚", "", "fāng", "right open box", 2, "区、医、匠"),
        KangxiRadical(23, "匸", "", "xǐ", "hiding enclosure", 2, "匹、匿"),
        KangxiRadical(24, "十", "", "shí", "ten, complete", 2, "千、午、半、南"),
        KangxiRadical(25, "卜", "", "bǔ", "divination", 2, "占、卡、卧"),
        KangxiRadical(26, "卩", "㔾", "jié", "seal, kneeling person", 2, "卫、印、危、却"),
        KangxiRadical(27, "厂", "", "hǎn", "cliff", 2, "历、原、厚、厅"),
        KangxiRadical(28, "厶", "", "sī", "private, cocoon", 2, "去、参、县"),
        KangxiRadical(29, "又", "", "yòu", "again, right hand", 2, "友、双、发、取"),

        // 3 strokes (30–60)
        KangxiRadical(30, "口", "", "kǒu", "mouth, opening", 3, "吃、喝、叫、听"),
        KangxiRadical(31, "囗", "", "wéi", "enclosure, surround", 3, "国、回、园、四"),
        KangxiRadical(32, "土", "", "tǔ", "earth, soil", 3, "地、城、场、坐"),
        KangxiRadical(33, "士", "", "shì", "scholar, warrior", 3, "声、壳、壮"),
        KangxiRadical(34, "夂", "", "zhǐ", "go slowly", 3, "冬、各、条"),
        KangxiRadical(35, "夊", "", "suī", "go slowly, trailing foot", 3, "夏、复、爱"),
        KangxiRadical(36, "夕", "", "xī", "evening, dusk", 3, "外、多、夜、梦"),
        KangxiRadical(37, "大", "", "dà", "big, great", 3, "天、太、夫、奇"),
        KangxiRadical(38, "女", "", "nǚ", "woman, female", 3, "好、妈、姐、她"),
        KangxiRadical(39, "子", "", "zǐ", "child, seed", 3, "字、学、孩、孙"),
        KangxiRadical(40, "宀", "", "mián", "roof, house", 3, "家、安、字、定"),
        KangxiRadical(41, "寸", "", "cùn", "inch, thumb", 3, "对、封、导、射"),
        KangxiRadical(42, "小", "⺌", "xiǎo", "small, little", 3, "少、尖、尚、尝"),
        KangxiRadical(43, "尢", "尣", "wāng", "lame, bent leg", 3, "就、尤、尴尬"),
        KangxiRadical(44, "尸", "", "shī", "corpse, body", 3, "居、屋、层、尾"),
        KangxiRadical(45, "屮", "", "chè", "sprout", 3, "屯、出"),
        KangxiRadical(46, "山", "", "shān", "mountain, hill", 3, "岁、岛、峰、岸"),
        KangxiRadical(47, "巛", "川", "chuān", "river, stream", 3, "川、州、巡、巢"),
        KangxiRadical(48, "工", "", "gōng", "work, craft", 3, "左、差、巧、巨"),
        KangxiRadical(49, "己", "已, 巳", "jǐ", "self, oneself", 3, "已、巴、改、巷"),
        KangxiRadical(50, "巾", "", "jīn", "cloth, turban, towel", 3, "市、布、师、帮"),
        KangxiRadical(51, "干", "", "gān", "dry, shield", 3, "平、年、幸、并"),
        KangxiRadical(52, "幺", "乡", "yāo", "short thread, tiny", 3, "幼、几、幽"),
        KangxiRadical(53, "广", "", "guǎng", "dotted cliff, shelter", 3, "店、座、底、庭"),
        KangxiRadical(54, "廴", "", "yǐn", "long stride", 3, "建、延、廷"),
        KangxiRadical(55, "廾", "", "gǒng", "two hands joined", 3, "开、弄、弃、弊"),
        KangxiRadical(56, "弋", "", "yì", "shoot with bow, arrow", 3, "式、武、代"),
        KangxiRadical(57, "弓", "", "gōng", "bow", 3, "张、强、引、弟"),
        KangxiRadical(58, "彐", "彑", "jì", "snout, pig head", 3, "归、录、雪、寻"),
        KangxiRadical(59, "彡", "", "shān", "bristle, beard, rays", 3, "形、彩、影、须"),
        KangxiRadical(60, "彳", "", "chì", "step, slow walk", 3, "很、行、得、往"),

        // 4 strokes (61–94)
        KangxiRadical(61, "心", "忄, ⺗", "xīn", "heart, mind", 4, "想、思、忙、快"),
        KangxiRadical(62, "戈", "", "gē", "halberd, spear", 4, "我、战、成、或"),
        KangxiRadical(63, "戶", "户", "hù", "door, household", 4, "房、所、扇、扁"),
        KangxiRadical(64, "手", "扌", "shǒu", "hand", 4, "打、找、拿、把"),
        KangxiRadical(65, "支", "", "zhī", "branch, support", 4, "支、枝、技"),
        KangxiRadical(66, "攴", "攵", "pū", "rap, strike lightly", 4, "放、教、改、故"),
        KangxiRadical(67, "文", "", "wén", "script, literature", 4, "文、斋、斑"),
        KangxiRadical(68, "斗", "", "dǒu", "dipper, measure", 4, "料、斜、斟"),
        KangxiRadical(69, "斤", "", "jīn", "axe, catty", 4, "新、断、斯、所"),
        KangxiRadical(70, "方", "", "fāng", "square, direction", 4, "旁、旅、族、施"),
        KangxiRadical(71, "无", "旡", "wú", "not, without", 4, "无、既"),
        KangxiRadical(72, "日", "", "rì", "sun, day", 4, "明、时、早、星"),
        KangxiRadical(73, "曰", "", "yuē", "say, speak", 4, "书、最、会、曲"),
        KangxiRadical(74, "月", "", "yuè", "moon, month", 4, "明、朋、期、望"),
        KangxiRadical(75, "木", "", "mù", "tree, wood", 4, "林、树、桌、杯"),
        KangxiRadical(76, "欠", "", "qiàn", "lack, yawn, owe", 4, "欢、歌、次、吹"),
        KangxiRadical(77, "止", "", "zhǐ", "stop, foot", 4, "正、步、武、此"),
        KangxiRadical(78, "歹", "歺", "dǎi", "bad, death, decay", 4, "死、残、殊、列"),
        KangxiRadical(79, "殳", "", "shū", "weapon, lance", 4, "段、杀、毁、殿"),
        KangxiRadical(80, "毋", "母", "wú", "do not, mother", 4, "母、每、毒"),
        KangxiRadical(81, "比", "", "bǐ", "compare", 4, "比、毕、皆"),
        KangxiRadical(82, "毛", "", "máo", "fur, hair, feather", 4, "笔、毯、毫"),
        KangxiRadical(83, "氏", "", "shì", "clan, family name", 4, "民、纸、昏"),
        KangxiRadical(84, "气", "", "qì", "steam, air, breath", 4, "气、氧、氛"),
        KangxiRadical(85, "水", "氵, 氺", "shuǐ", "water", 4, "河、海、洗、湖"),
        KangxiRadical(86, "火", "灬", "huǒ", "fire", 4, "热、灯、烧、点"),
        KangxiRadical(87, "爪", "爫", "zhǎo", "claw, talon", 4, "爬、爱、采、受"),
        KangxiRadical(88, "父", "", "fù", "father", 4, "爸、爷、斧"),
        KangxiRadical(89, "爻", "", "yáo", "trigram lines, mix", 4, "爽、尔"),
        KangxiRadical(90, "爿", "丬", "qiáng", "split wood, bed frame", 4, "床、墙、状、壮"),
        KangxiRadical(91, "片", "", "piàn", "slice, flat piece", 4, "版、牌、牍"),
        KangxiRadical(92, "牙", "", "yá", "fang, tooth", 4, "牙、雅、穿"),
        KangxiRadical(93, "牛", "牜", "niú", "cow, ox", 4, "物、特、牧、牵"),
        KangxiRadical(94, "犬", "犭", "quǎn", "dog, beast", 4, "狗、猫、狼、独"),

        // 5 strokes (95–117)
        KangxiRadical(95, "玄", "", "xuán", "dark, profound", 5, "玄、率、兹"),
        KangxiRadical(96, "玉", "王", "yù", "jade, jewel", 5, "玩、现、球、理"),
        KangxiRadical(97, "瓜", "", "guā", "melon", 5, "瓜、孤、瓢"),
        KangxiRadical(98, "瓦", "", "wǎ", "tile, pottery", 5, "瓶、瓷、瓮"),
        KangxiRadical(99, "甘", "", "gān", "sweet", 5, "甜、甚、某"),
        KangxiRadical(100, "生", "", "shēng", "life, give birth", 5, "生、产、胜、姓"),
        KangxiRadical(101, "用", "", "yòng", "use", 5, "用、甩、甫"),
        KangxiRadical(102, "田", "", "tián", "field", 5, "男、界、留、画"),
        KangxiRadical(103, "疋", "⺪", "pǐ", "bolt of cloth, foot", 5, "疏、疑、蛋"),
        KangxiRadical(104, "疒", "", "nè", "sickness, disease", 5, "病、疼、痛、瘦"),
        KangxiRadical(105, "癶", "", "bō", "dotted tent, legs apart", 5, "登、发、癸"),
        KangxiRadical(106, "白", "", "bái", "white", 5, "百、的、皇、皆"),
        KangxiRadical(107, "皮", "", "pí", "skin, hide", 5, "皮、皱、破"),
        KangxiRadical(108, "皿", "", "mǐn", "dish, vessel", 5, "盆、盘、盒、盖"),
        KangxiRadical(109, "目", "", "mù", "eye", 5, "看、眼、睡、相"),
        KangxiRadical(110, "矛", "", "máo", "spear, lance", 5, "矛、柔、雾"),
        KangxiRadical(111, "矢", "", "shǐ", "arrow", 5, "知、短、矮、族"),
        KangxiRadical(112, "石", "", "shí", "stone, rock", 5, "破、硬、研、碗"),
        KangxiRadical(113, "示", "礻", "shì", "spirit, altar, show", 5, "神、祝、礼、福"),
        KangxiRadical(114, "禸", "", "róu", "track, footprint", 5, "离、禹、禽"),
        KangxiRadical(115, "禾", "", "hé", "grain, standing cereal", 5, "秋、种、科、和"),
        KangxiRadical(116, "穴", "", "xué", "cave, hole", 5, "空、穿、窗、突"),
        KangxiRadical(117, "立", "", "lì", "stand, establish", 5, "站、童、端、章"),

        // 6 strokes (118–146)
        KangxiRadical(118, "竹", "⺮", "zhú", "bamboo", 6, "笑、笔、第、算"),
        KangxiRadical(119, "米", "", "mǐ", "rice", 6, "粉、粮、粗、糖"),
        KangxiRadical(120, "糸", "纟, 糹", "mì", "silk, thread", 6, "红、绿、纸、给"),
        KangxiRadical(121, "缶", "", "fǒu", "earthenware jar", 6, "缺、缸、罐"),
        KangxiRadical(122, "网", "罒, 罓", "wǎng", "net", 6, "罗、罪、置、罚"),
        KangxiRadical(123, "羊", "⺶, ⺷", "yáng", "sheep, goat", 6, "美、群、鲜、着"),
        KangxiRadical(124, "羽", "", "yǔ", "feather, wing", 6, "习、翻、翼、翠"),
        KangxiRadical(125, "老", "耂", "lǎo", "old", 6, "考、者、孝"),
        KangxiRadical(126, "而", "", "ér", "and, beard", 6, "耐、耍、需"),
        KangxiRadical(127, "耒", "", "lěi", "plow", 6, "耕、耗、耘"),
        KangxiRadical(128, "耳", "", "ěr", "ear", 6, "听、联、职、聊"),
        KangxiRadical(129, "聿", "肀", "yù", "writing brush", 6, "建、肃、肆、笔"),
        KangxiRadical(130, "肉", "月", "ròu", "meat, flesh, body", 6, "胖、脸、脚、能"),
        KangxiRadical(131, "臣", "", "chén", "minister, official", 6, "卧、临、贤"),
        KangxiRadical(132, "自", "", "zì", "self, nose", 6, "自、臭、息"),
        KangxiRadical(133, "至", "", "zhì", "arrive, reach", 6, "到、致、室、台"),
        KangxiRadical(134, "臼", "", "jiù", "mortar", 6, "旧、舅、兴、举"),
        KangxiRadical(135, "舌", "", "shé", "tongue", 6, "话、甜、乱、舒"),
        KangxiRadical(136, "舛", "", "chuǎn", "oppose, contrary", 6, "舞、瞬"),
        KangxiRadical(137, "舟", "", "zhōu", "boat, ship", 6, "船、航、般、舰"),
        KangxiRadical(138, "艮", "", "gèn", "stopping, stubborn", 6, "很、跟、眼、良"),
        KangxiRadical(139, "色", "", "sè", "color, appearance", 6, "色、绝、艳"),
        KangxiRadical(140, "艸", "艹", "cǎo", "grass, plant", 6, "花、草、茶、菜"),
        KangxiRadical(141, "虍", "", "hū", "tiger stripes", 6, "虎、虑、虚、处"),
        KangxiRadical(142, "虫", "", "chóng", "insect, worm", 6, "虾、蛇、蜜、蛋"),
        KangxiRadical(143, "血", "", "xuè", "blood", 6, "血、众、恤"),
        KangxiRadical(144, "行", "", "xíng", "walk, go, row", 6, "街、卫、衡、衍"),
        KangxiRadical(145, "衣", "衤", "yī", "clothes, garment", 6, "衬、衫、裤、装"),
        KangxiRadical(146, "襾", "西, 覀", "yà", "cover, west", 6, "西、要、覆、票"),

        // 7 strokes (147–166)
        KangxiRadical(147, "見", "见", "jiàn", "see, meet", 7, "见、观、觉、视"),
        KangxiRadical(148, "角", "", "jiǎo", "horn, corner", 7, "解、触、嘴"),
        KangxiRadical(149, "言", "讠", "yán", "speech, words", 7, "说、话、语、请"),
        KangxiRadical(150, "谷", "", "gǔ", "valley", 7, "谷、欲、俗、容"),
        KangxiRadical(151, "豆", "", "dòu", "bean, vessel", 7, "豆、短、丰、登"),
        KangxiRadical(152, "豕", "", "shǐ", "pig, boar", 7, "家、象、豪、猪"),
        KangxiRadical(153, "豸", "", "zhì", "badger, beast", 7, "貌、豹、貂"),
        KangxiRadical(154, "貝", "贝", "bèi", "shell, money, treasure", 7, "买、卖、贵、财"),
        KangxiRadical(155, "赤", "", "chì", "red, bare", 7, "赤、赫、赦"),
        KangxiRadical(156, "走", "", "zǒu", "walk, run", 7, "起、赶、越、超"),
        KangxiRadical(157, "足", "⻊", "zú", "foot, enough", 7, "跑、跳、路、踢"),
        KangxiRadical(158, "身", "", "shēn", "body", 7, "躺、躲、射、躯"),
        KangxiRadical(159, "車", "车", "chē", "cart, vehicle", 7, "车、轻、软、较"),
        KangxiRadical(160, "辛", "", "xīn", "bitter, spicy, toil", 7, "辣、办、辞、辩"),
        KangxiRadical(161, "辰", "", "chén", "morning, dragon", 7, "农、晨、震、振"),
        KangxiRadical(162, "辵", "辶", "chuò", "walk, movement", 7, "这、进、远、道"),
        KangxiRadical(163, "邑", "阝(right)", "yì", "city, town", 7, "那、都、部、邻"),
        KangxiRadical(164, "酉", "", "yǒu", "wine jar, alcohol", 7, "酒、酸、醒、配"),
        KangxiRadical(165, "釆", "", "biàn", "distinguish, separate", 7, "释、番、审、悉"),
        KangxiRadical(166, "里", "", "lǐ", "village, mile, inside", 7, "重、野、量"),

        // 8 strokes (167–175)
        KangxiRadical(167, "金", "钅", "jīn", "metal, gold", 8, "钱、铁、错、钟"),
        KangxiRadical(168, "長", "长", "cháng", "long, chief, grow", 8, "长、张、帐"),
        KangxiRadical(169, "門", "门", "mén", "gate, door", 8, "问、间、闻、闭"),
        KangxiRadical(170, "阜", "阝(left)", "fù", "mound, hill, dam", 8, "院、除、队、阳"),
        KangxiRadical(171, "隶", "", "lì", "slave, capture", 8, "隶、康、逮"),
        KangxiRadical(172, "隹", "", "zhuī", "short-tailed bird", 8, "难、准、集、雄"),
        KangxiRadical(173, "雨", "⻗", "yǔ", "rain, weather", 8, "雪、云、雷、零"),
        KangxiRadical(174, "靑", "青", "qīng", "blue-green, young", 8, "静、请、情、清"),
        KangxiRadical(175, "非", "", "fēi", "wrong, not", 8, "靠、排、悲、罪"),

        // 9 strokes (176–186)
        KangxiRadical(176, "面", "", "miàn", "face, surface", 9, "面、缅、腼"),
        KangxiRadical(177, "革", "", "gé", "leather, rawhide", 9, "鞋、靶、鞭、勒"),
        KangxiRadical(178, "韋", "韦", "wéi", "tanned leather", 9, "韦、韩、韧、违"),
        KangxiRadical(179, "韭", "", "jiǔ", "leek, scallion", 9, "韭、薤"),
        KangxiRadical(180, "音", "", "yīn", "sound, tone", 9, "音、响、章、意"),
        KangxiRadical(181, "頁", "页", "yè", "head, leaf, page", 9, "题、顺、领、颗"),
        KangxiRadical(182, "風", "风", "fēng", "wind", 9, "风、飘、刮、飒"),
        KangxiRadical(183, "飛", "飞", "fēi", "fly", 9, "飞、翔"),
        KangxiRadical(184, "食", "饣, 飠", "shí", "eat, food", 9, "饭、饿、馆、饺"),
        KangxiRadical(185, "首", "", "shǒu", "head, chief", 9, "首、道、导"),
        KangxiRadical(186, "香", "", "xiāng", "fragrant, incense", 9, "香、馨"),

        // 10 strokes (187–194)
        KangxiRadical(187, "馬", "马", "mǎ", "horse", 10, "马、骑、验、驾"),
        KangxiRadical(188, "骨", "", "gǔ", "bone", 10, "骨、滑、髓、骸"),
        KangxiRadical(189, "高", "", "gāo", "tall, high", 10, "高、搞、稿、亮"),
        KangxiRadical(190, "髟", "", "biāo", "long hair", 10, "发、胡、松、髦"),
        KangxiRadical(191, "鬥", "斗", "dòu", "fight, struggle", 10, "闹、斗、魁"),
        KangxiRadical(192, "鬯", "", "chàng", "sacrificial wine", 10, "郁、鬯"),
        KangxiRadical(193, "鬲", "", "lì", "cauldron, tripod", 10, "隔、融、隔"),
        KangxiRadical(194, "鬼", "", "guǐ", "ghost, spirit", 10, "鬼、魂、魔、魅"),

        // 11 strokes (195–200)
        KangxiRadical(195, "魚", "鱼", "yú", "fish", 11, "鱼、鲜、鲁、鲸"),
        KangxiRadical(196, "鳥", "鸟", "niǎo", "bird", 11, "鸡、鸭、鹅、鸣"),
        KangxiRadical(197, "鹵", "卤", "lǔ", "salt, brine", 11, "卤、咸、盐、碱"),
        KangxiRadical(198, "鹿", "", "lù", "deer", 11, "鹿、丽、麟、麓"),
        KangxiRadical(199, "麥", "麦", "mài", "wheat, grain", 11, "麦、面、麸"),
        KangxiRadical(200, "麻", "", "má", "hemp, numb", 11, "麻、磨、魔、摩"),

        // 12 strokes (201–204)
        KangxiRadical(201, "黃", "黄", "huáng", "yellow", 12, "黄、横、广"),
        KangxiRadical(202, "黍", "", "shǔ", "millet", 12, "黎、黏、黍"),
        KangxiRadical(203, "黑", "", "hēi", "black, dark", 12, "黑、默、墨、点"),
        KangxiRadical(204, "黹", "", "zhǐ", "embroidery, needlework", 12, "黹、黼"),

        // 13 strokes (205–208)
        KangxiRadical(205, "黽", "黾", "mǐn", "frog, toad, strive", 13, "黾、蝇、鳌"),
        KangxiRadical(206, "鼎", "", "dǐng", "tripod cauldron", 13, "鼎、鼐"),
        KangxiRadical(207, "鼓", "", "gǔ", "drum", 13, "鼓、彭、瞽"),
        KangxiRadical(208, "鼠", "", "shǔ", "rat, mouse", 13, "鼠、鼬、鼹"),

        // 14 strokes (209–210)
        KangxiRadical(209, "鼻", "", "bí", "nose", 14, "鼻、鼾、齁"),
        KangxiRadical(210, "齊", "齐", "qí", "even, uniform", 14, "齐、济、剂、挤"),

        // 15 strokes (211)
        KangxiRadical(211, "齒", "齿", "chǐ", "tooth, age", 15, "齿、龄、咬、龈"),

        // 16 strokes (212–213)
        KangxiRadical(212, "龍", "龙", "lóng", "dragon", 16, "龙、笼、宠、庞"),
        KangxiRadical(213, "龜", "龟", "guī", "turtle, tortoise", 16, "龟、秋"),

        // 17 strokes (214)
        KangxiRadical(214, "龠", "", "yuè", "flute, bamboo pipe", 17, "钥、跃、吁")
    )
}
