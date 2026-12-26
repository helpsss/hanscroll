package com.example.data.dictionary

/**
 * Lightweight local heuristic detector for Chinese & transliterated fantasy character names.
 * Runs fully offline inside the reader to keep character names grouped as clickable tokens
 * and tagged as "Character name" in popovers.
 */
object ChineseNameDetector {

    private val commonSurnames: Set<Char> = setOf(
        '王', '李', '张', '刘', '陈', '杨', '赵', '黄', '周', '吴',
        '徐', '孙', '胡', '朱', '高', '林', '何', '郭', '马', '罗',
        '梁', '宋', '郑', '谢', '韩', '唐', '冯', '于', '董', '萧',
        '程', '曹', '袁', '邓', '许', '傅', '沈', '曾', '彭', '吕',
        '苏', '卢', '蒋', '蔡', '贾', '丁', '魏', '薛', '叶', '阎',
        '余', '潘', '杜', '戴', '夏', '钟', '汪', '田', '任', '姜',
        '范', '方', '石', '姚', '谭', '廖', '邹', '熊', '金', '陆',
        '郝', '孔', '白', '崔', '康', '毛', '邱', '秦', '江', '史',
        '顾', '侯', '邵', '孟', '龙', '万', '段', '雷', '钱', '汤',
        '尹', '黎', '易', '常', '武', '乔', '贺', '赖', '龚', '文',
        '楚', '莫', '洛', '纪', '裴', '霍', '宁', '蓝', '安', '季',
        '温', '穆', '曲', '冷', '风', '云', '燕', '花', '司', '欧',
        '南', '北', '上', '皇', '诸', '东'
    )

    private val translitChars: Set<Char> = setOf(
        '克', '莱', '恩', '奥', '黛', '丽', '阿', '尔', '杰', '维',
        '亚', '伊', '斯', '洛', '卡', '尼', '诺', '菲', '玛', '娜',
        '伯', '德', '弗', '格', '哈', '赫', '基', '拉', '兰', '雷',
        '伦', '罗', '马', '梅', '米', '莫', '穆', '帕', '佩', '普',
        '瑞', '萨', '赛', '桑', '瑟', '森', '莎', '索', '塔', '泰',
        '特', '托', '瓦', '威', '温', '沃', '西', '希', '夏', '休',
        '雅', '尤', '扎', '查', '詹', '乔', '蒂', '迪', '波', '布',
        '达', '戴', '丹', '杜', '法', '芬', '科', '库', '利', '列',
        '琳', '鲁', '迈', '麦', '曼', '蒙', '妮', '欧', '皮', '奇',
        '琪', '萨', '珊', '丝', '坦', '汤', '提', '图', '薇', '韦',
        '沃', '锡', '悉', '依', '扎', '弗', '朗', '瑟', '娜', '莉'
    )

    private val notNameChars: Set<Char> = setOf(
        '的', '了', '吗', '呢', '吧', '啊', '呀', '啦', '哦', '嗯',
        '是', '不', '没', '有', '在', '这', '那', '很', '太', '都',
        '也', '还', '就', '只', '又', '和', '与', '及', '或', '但',
        '而', '却', '因', '所', '为', '把', '被', '让', '给', '从',
        '向', '对', '跟', '比', '更', '最', '要', '会', '能', '可',
        '得', '地', '着', '过', '我', '你', '他', '她', '它', '们',
        '谁', '哪', '什', '么', '怎', '为', '说', '问', '笑', '道',
        '看', '听', '想', '觉', '知', '走', '跑', '坐', '站', '吃',
        '喝', '去', '来', '回', '到', '出', '进', '上', '下', '开',
        '关', '中', '里', '外', '前', '后', '年', '月', '日', '天',
        '时', '点', '分', '个', '只', '条', '张', '位', '种', '样',
        '一', '二', '三', '四', '五', '六', '七', '八', '九', '十',
        '百', '千', '万', '几', '多', '少', '大', '小', '长', '短',
        '好', '坏', '新', '旧', '第', '章', '节', '回', '卷', '完',
        '此', '其', '该', '已', '经', '正', '将', '并', '则', '即'
    )

    private val dialogueVerbRegex = Regex(
        """([\u4e00-\u9fff]{2,4})(?:说道|问道|笑道|冷笑道|冷哼道|开口道|叹道|低声道|轻声道|大声道|沉声道|喃喃道|皱眉道|喝道|喊道|吼道|答道|回道|叹了口气|摇摇头|点点头|皱了皱眉|笑了笑|愣了一下|心中一凛|心中暗道|目光一闪|眉头一皱|开口|转身|抬头|低头|笑了|冷哼|叹息)"""
    )

    private val honorificRegex = Regex(
        """([\u4e00-\u9fff]{2,4})(?:先生|小姐|公子|少爷|少主|师兄|师姐|师弟|师妹|师父|长老|宗主|掌柜|老板|大人|殿下|陛下|王爷|夫人|姑娘|队长|教授|博士|警官|医生|校长|局长|执事|神父|主教|船长)"""
    )

    private val middleDotNameRegex = Regex(
        """([\u4e00-\u9fff]{2,4})·([\u4e00-\u9fff]{2,4})"""
    )

    private val commonNonNames = setOf(
        "他们", "我们", "你们", "她们", "自己", "对方", "众人", "大家", "有人", "没人",
        "所有", "突然", "忽然", "慢慢", "缓缓", "静静", "轻轻", "微微", "淡淡", "冷冷",
        "立刻", "顿时", "随即", "马上", "于是", "因此", "虽然", "但是", "不过", "然而",
        "仿佛", "似乎", "好像", "原来", "其实", "竟然", "果然", "终于", "已经", "正在",
        "一直", "一起", "一边", "那个", "这个", "什么", "怎么", "哪里", "这里", "那里",
        "现在", "刚才", "刚才", "以后", "以前", "时候", "时间", "今天", "昨天", "明天",
        "老人", "青年", "少年", "女孩", "男孩", "女人", "男人", "朋友", "老师", "学生",
        "孩子", "老板", "掌柜", "师父", "弟子", "修士", "敌人", "对手", "同伴", "声音",
        "心中", "眼里", "手中", "身上", "脸上", "嘴角", "眉头", "目光", "脸色", "神色",
        "没有", "知道", "觉得", "开始", "离开", "出现", "发现", "回答", "说话", "看着"
    )

    /**
     * Guardrail shared with HanLP NER so 2-char literary/classical words (e.g. 修为, 废去, 秘旨)
     * whose first character happens to be a rare surname are never mislabeled as person names.
     */
    fun isPlausiblePersonName(word: String, isForeign: Boolean = false): Boolean {
        if (word.length !in 2..6) return false
        if (word in commonNonNames) return false
        if (word.any { !PinyinUtils.isCjkChar(it) }) return false
        if (isForeign) {
            return word.none { it in notNameChars }
        }
        if (word.any { it in notNameChars }) return false
        if (word.length == 2 && word.first() !in commonSurnames) return false
        return true
    }

    /**
     * Scans full article text (title + body) and returns high-confidence detected character names.
     */
    fun detectNames(text: String, knownLexiconWords: (String) -> Boolean): Set<String> {
        if (text.length < 6) return emptySet()
        val scoreMap = HashMap<String, Int>()

        fun bump(raw: String, weight: Int) {
            val candidate = raw.trim()
            if (candidate.length !in 2..4) return
            if (candidate in commonNonNames) return
            if (candidate.any { !PinyinUtils.isCjkChar(it) }) return
            if (candidate.any { it in notNameChars }) return
            if (knownLexiconWords(candidate)) return
            scoreMap[candidate] = (scoreMap[candidate] ?: 0) + weight
        }

        // 1. Middle-dot foreign names like 克莱恩·莫雷蒂 -> trust both parts
        for (match in middleDotNameRegex.findAll(text)) {
            val first = match.groupValues[1]
            val last = match.groupValues[2]
            if (first.length in 2..4 && first.none { it in notNameChars }) {
                scoreMap[first] = (scoreMap[first] ?: 0) + 6
            }
            if (last.length in 2..4 && last.none { it in notNameChars }) {
                scoreMap[last] = (scoreMap[last] ?: 0) + 4
            }
        }

        // 2. Context before dialogue / action verbs (very high signal on web novels)
        for (match in dialogueVerbRegex.findAll(text)) {
            val chunk = match.groupValues[1]
            val candidates = listOf(
                chunk.takeLast(2),
                if (chunk.length >= 3) chunk.takeLast(3) else ""
            )
            for (c in candidates) {
                if (c.isEmpty()) continue
                val startsSurname = c.first() in commonSurnames
                val looksTranslit = c.length in 2..4 && c.count { it in translitChars } >= (c.length - 1).coerceAtLeast(2)
                when {
                    startsSurname && c.length in 2..3 -> bump(c, 3)
                    looksTranslit -> bump(c, 3)
                }
            }
            if (chunk.length in 3..4 && chunk.count { it in translitChars } >= 2) {
                bump(chunk, 3)
            }
        }

        // 3. Name directly before honorific/title (e.g., 林师兄, 周先生, 克莱恩先生)
        for (match in honorificRegex.findAll(text)) {
            val chunk = match.groupValues[1]
            if (chunk.length >= 2 && chunk.first() in commonSurnames) {
                bump(chunk.take(3).let { if (it.length == 3 && !knownLexiconWords(it)) it else chunk.take(2) }, 3)
            } else if (chunk.length >= 2 && chunk.count { it in translitChars } >= 2) {
                bump(chunk, 3)
            }
        }

        // 4. Frequent transliterated 2-4 char sequences (helps Qidian Western-fantasy novels)
        val freqTranslitRegex = Regex("""[\u4e00-\u9fff]{3,4}""")
        val translitCounts = HashMap<String, Int>()
        for (match in freqTranslitRegex.findAll(text)) {
            val word = match.value
            if (word.any { it in notNameChars }) continue
            if (word.count { it in translitChars } >= word.length - 0) {
                if (!knownLexiconWords(word) && word !in commonNonNames) {
                    translitCounts[word] = (translitCounts[word] ?: 0) + 1
                }
            }
        }
        for ((w, count) in translitCounts) {
            if (count >= 2) {
                scoreMap[w] = (scoreMap[w] ?: 0) + count * 2
            }
        }

        // Keep only strong candidates (score >= 3), preferring longer matches if overlapping
        val strong = scoreMap.entries
            .filter { it.value >= 3 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length })
            .map { it.key }
            .take(30)

        return strong.toSet()
    }
}
