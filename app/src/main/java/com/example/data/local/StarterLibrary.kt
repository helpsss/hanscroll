package com.example.data.local

import com.example.data.dictionary.PinyinUtils

object StarterLibrary {

    fun starterArticles(): List<ArticleEntity> {
        val now = System.currentTimeMillis()
        val raw = listOf(
            // HSK 1
            ArticleSeed(
                title = "早晨的咖啡店",
                englishTitle = "The Morning Coffee Shop",
                author = "安然",
                category = "Graded Reader",
                hskLevel = 1,
                coverKey = "coffee",
                body = """
                    今天天气很好，太阳出来了。早上八点，我去家旁边的咖啡店。

                    店里很干净，也很安静。我喜欢坐在窗户旁边，看外面的人走路。

                    我点了一杯热咖啡和一块面包。咖啡很香，面包很好吃。

                    我的朋友也来了。我们一边喝咖啡，一边说话，觉得非常高兴。

                    明天早上，我们还要一起再来这里看书。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "守株待兔",
                englishTitle = "Waiting by the Tree Stump",
                author = "韩非子 · 改编",
                category = "Classic Fable",
                hskLevel = 1,
                coverKey = "rabbit",
                body = """
                    从前，有一个农民，他每天都在田里干活。田边有一棵老树。

                    有一天上午，一只小白兔从草里跑出来。它跑得太快了，不小心撞在树上，晕倒了。

                    农民跑过去，高兴地把白兔带回家，做了一顿很好吃的晚饭。

                    他想：“每天干活太累了。如果我每天坐在这里等，一定还会有白兔自己跑过来。”

                    从那天以后，他再也不去田里干活了，每天只坐在树旁边等。很多天过去了，一只白兔也没有来，他的田里却长满了草。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "雨天的猫",
                englishTitle = "The Rainy-Day Cat",
                author = "安然",
                category = "Graded Reader",
                hskLevel = 1,
                coverKey = "raincat",
                body = """
                    今天晚上，外面下着小雨，天很黑，也有一点冷。

                    我回到家门口，听见轻轻的叫声。低头一看，门边坐着一只小小的橘猫。

                    它的毛湿了一点，看着我，没有跑开。我进屋拿了一条干净的毛巾和一小碗热牛奶。

                    小猫喝完牛奶，舒服地趴在门口的台阶上，慢慢闭上了眼睛。

                    雨停以后，月亮出来了。第二天早上我打开门，那只小猫又坐在那里等我。
                """.trimIndent()
            ),

            // HSK 2
            ArticleSeed(
                title = "山间茶屋",
                englishTitle = "The Mountain Teahouse",
                author = "林清",
                category = "Graded Reader",
                hskLevel = 2,
                coverKey = "tea",
                body = """
                    每天早上，山间的雾气慢慢散开。在一条安静的小路旁边，有一座小小的木头茶屋。茶屋的门口种着很多绿色的竹子，风吹过的时候，竹叶轻轻响起。

                    茶屋的老板是一位老人。他总是很早起床，打开木窗，泡一壶热茶。阳光从窗外照进来，洒在旧旧的木桌上，空气里散发着淡淡的茶香。

                    今天早上，一位年轻的旅人走近茶屋。他走了很远的路，觉得有点累。他推开木门，找了一个窗边的位置坐下，轻声说：“老板，请给我一杯热茶。”

                    老人笑着点头，倒满一杯绿茶，递给旅人。旅人端起茶杯，慢慢喝了一口。茶水很暖，味道清淡，让人觉得特别舒服。

                    窗外是一座安静的山，远处有几只鸟飞过天空。旅人打开随身带着的笔记本，写下了今天的心情：有时候，最美好的休息，就是喝一杯热茶，看看山间的云。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "狐假虎威",
                englishTitle = "The Fox Borrowing the Tiger's Might",
                author = "战国策 · 改编",
                category = "Classic Fable",
                hskLevel = 2,
                coverKey = "fox",
                body = """
                    森林里有一只大老虎，它每天都在找东西吃。有一天，老虎抓住了一只小狐狸。

                    狐狸非常害怕，但是它很聪明。它抬起头，大声对老虎说：“你不能吃我！老天让我做森林里的百兽之王，如果你吃了我，大家都会生气的。”

                    老虎半信半疑。狐狸笑着说：“不相信的话，你跟我一起去森林里走一走，看看别的动物怕不怕我。”

                    老虎同意了。狐狸走在前面，昂着头，样子很神气；大老虎紧紧跟在狐狸的后面。

                    小鹿、野猪和小鸟远远看见它们，全都吓得赶快跑掉了。老虎以为动物们真的怕狐狸，就放了狐狸。其实，大家怕的只是跟在后面的老虎。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "画蛇添足",
                englishTitle = "Adding Feet to a Snake",
                author = "战国策 · 改编",
                category = "Classic Fable",
                hskLevel = 2,
                coverKey = "snake",
                body = """
                    古时候，楚国有一户人家祭祀完以后，赏给手下的人一壶好酒。

                    大家数了数人数，觉得一壶酒分给这么多人不够喝，一个人喝又正好。于是有人提议：“我们比赛在地上画蛇，谁先画完，这壶酒就归谁。”

                    所有人立刻拿起树枝，认真地在泥地上画起来。其中一个人画得特别快，没过多久就画好了一条蛇。

                    他看看旁边的人，大家都还没画完，心里非常得意。他一手拿起酒壶，一手继续画，笑着说：“时间还多得很，我还能给蛇画上脚呢！”

                    就在他画完蛇脚的时候，另一个人已经画好了蛇，一把夺过酒壶说：“蛇本来就没有脚，你给它画上脚，那就不是蛇了！”说完，那个人高高兴兴地把酒喝光了。
                """.trimIndent()
            ),

            // HSK 3
            ArticleSeed(
                title = "古镇灯火",
                englishTitle = "Lanterns of the Old Canal Town",
                author = "周晚",
                category = "Folktale",
                hskLevel = 3,
                coverKey = "lantern",
                body = """
                    黄昏的时候，古镇变得格外宁静。太阳慢慢落下，暮色笼罩了石桥和古老的屋檐。河边的人家开始一盏一盏点亮红色的灯笼。

                    河水静静流淌，温暖的灯光倒映在水面上，像一条流动的星河。一条小船从石桥下面缓缓穿过，水面上散开了一圈一圈温柔的波纹。

                    老掌柜站在茶馆的门口，望着河面微笑。他记得自己小时候，每当黄昏来临，孩子们都会沿着石板路跑来跑去，看着灯火照亮整条街。

                    多年以后，虽然城市越来越热闹，但是这座古镇依旧保持着从前的习惯。每到晚上，无论谁经过石桥，都能看见那一片柔软的红光。

                    一位远方的过客停下脚步，抬头看着灯笼，轻声感叹：原来有些记忆，一直像河边的灯火一样，安静地等待着归人。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "塞翁失马",
                englishTitle = "The Old Frontiersman's Horse",
                author = "淮南子 · 改编",
                category = "Classic Fable",
                hskLevel = 3,
                coverKey = "horse",
                body = """
                    从前，在北方边塞附近住着一位老人，大家叫他塞翁。有一天晚上，老人养的一匹好马不小心跑丢了。

                    邻居们听说以后，都赶来安慰他。老人却平静地笑着说：“丢了一匹马，怎么知道这不是一件好事呢？”

                    过了几个月，那匹马居然自己回来了，而且还带回了一匹非常强壮的骏马。邻居们又来向他道喜，老人却摇头说：“这说不定会带来麻烦呢。”

                    老人的儿子非常喜欢骑马。有一天，他骑着新来的骏马出去玩，结果不小心从马背上摔了下来，摔断了一条腿。大家再次来安慰，老人依然淡定地说：“也许这反而是件幸事。”

                    一年以后，北方发生了战争，村里所有健康的年轻人都被派去打仗，很多人再也没有回来。老人的儿子因为腿伤留在了家里，父子俩平安地度过了难关。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "愚公移山",
                englishTitle = "The Old Man Who Moved Mountains",
                author = "列子 · 改编",
                category = "Classic Fable",
                hskLevel = 3,
                coverKey = "mountains",
                body = """
                    从前，有一位名叫愚公的老人，年纪快九十岁了。他家门前横着两座很高很大的山，一家人每次出门都要绕很远的路。

                    有一天，愚公把全家人叫到一起，认真地说：“这两座山挡住了我们的路，我想和大家一起把它们搬走，修一条平直的大道，你们觉得怎么样？”家人纷纷点头同意。

                    第二天一早，愚公带着儿孙挑起竹筐，拿起锄头，开始一铲一铲地挖石头和泥土，再运到遥远的海边去倒。

                    河湾里有一位叫智叟的老人看见了，忍不住笑话他：“你年纪这么大了，连山角的一根草都动不了，怎么可能搬走这两座大山呢？”

                    愚公平静地回答：“我虽然老了，但是我还有儿子，儿子又有孙子，子子孙孙没有尽头，而山却不会再长高。只要坚持挖下去，总有一天能把山挖平。”

                    山神听见了这番话，十分敬佩愚公的决心，便向天帝禀报。天帝深受感动，派两位大力神背走了那两座大山。从此，愚公家门前变成了一片开阔平坦的土地。
                """.trimIndent()
            ),

            // HSK 4
            ArticleSeed(
                title = "秋天的笔记",
                englishTitle = "Notes from an Autumn Desk",
                author = "苏然",
                category = "Essay",
                hskLevel = 4,
                coverKey = "scholar",
                body = """
                    秋天是我最喜欢的季节。早晨的空气微凉，风吹过街角的银杏树，金黄的落叶一片一片飘落下来，像给大地盖上了一层薄薄的纸。

                    我习惯在午后整理书桌。翻开那本泛黄的笔记本，桌旁放着一支毛笔和一杯热茶。虽然现在大家常常使用手机记录生活，但是用笔在纸上写下文字，依然有一种特别的安心感。

                    每一次学习新的汉字，都像打开一扇小小的窗户。刚开始也许觉得陌生，读起来并不容易。只要保持耐心，每天读几页故事，记住几个有用的词语，进步就会在不知不觉中出现。

                    我们不必急着读完所有的书。阅读本来就是一场悠闲的旅行，沿着喜欢的句子慢慢前行，偶尔停下来欣赏窗外的阳光，就已经足够美好。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "江南春雨",
                englishTitle = "Spring Rain in Jiangnan",
                author = "林清",
                category = "Essay",
                hskLevel = 4,
                coverKey = "springrain",
                body = """
                    每到清明前后，江南便会落起绵绵不断的春雨。雨丝细得几乎看不见，却把整座小城轻轻笼罩在一层湿润的薄雾里。

                    清晨推开木窗，院墙外垂下的柳枝已经冒出嫩绿的新芽。雨滴顺着青灰色的瓦片滑落，滴在石板路上，发出清脆而有节奏的声响。

                    撑着一把油纸伞走进幽深的小巷，白墙上长着淡淡的青苔，空气中混着泥土与新茶的清香。街角的老茶铺已经生起了炉火，老板正忙着炒制刚采下来的明前龙井。

                    许多北方来的旅人总觉得江南的雨太长，衣服不容易干。可在本地人看来，正是这场不急不躁的春雨，才洗净了冬天的沉闷，让山河重新焕发出温柔的生机。

                    雨雾之中，小桥、流水与行人仿佛融成了一幅淡雅的水墨画。站在屋檐下听雨喝茶，时间似乎也跟着慢了下来。
                """.trimIndent()
            ),

            // HSK 5
            ArticleSeed(
                title = "云端星河",
                englishTitle = "Sea of Stars Above the Clouds",
                author = "顾言",
                category = "Fantasy",
                hskLevel = 5,
                coverKey = "starlight",
                body = """
                    传说在最高的山峰之上，有一片永远不会消失的云海。每当夜色降临，弯月升起，无数金色的星星便会闪烁在靛蓝色的天空之中。

                    年轻的少年背着长剑，沿着古老的山路缓缓向上行走。微风掠过松林，雾气在他脚下散开，仿佛整个世界都在此刻陷入了寂静。

                    山顶的凉亭里，师父已经守候了很久。他没有回头，只是静静凝视着远方的星河，轻声说道：“你终于来了。这片云海看似平静，却藏着无数古老的秘密。”

                    少年走近石桌，看见上面刻着淡淡的符文，在月光下散发着微弱的银光。那一刻，他突然明白，真正的力量从来不是匆忙追求而来，而是在漫长的等待与坚持中慢慢苏醒。

                    星光洒在两人的身上，山风吹起少年的衣角，属于他的远方旅程，才刚刚开始。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "竹林琴声",
                englishTitle = "Guqin in the Bamboo Grove",
                author = "沈墨",
                category = "Literary Story",
                hskLevel = 5,
                coverKey = "guqin",
                body = """
                    深秋的夜晚，月色如水，一位远行的琴师在山脚下迷了路。四周万籁俱寂，唯有清凉的山风穿过竹林，带来一阵阵沙沙的叶声。

                    正当他准备在石亭中歇脚时，林间深处忽然飘来几声清越的古琴声。琴音时而如高山危耸，沉稳雄浑；时而又如溪流绕石，清澈婉转。

                    琴师心头一震，顾不上夜露微寒，循着琴声沿着溪边小径走去。拨开最后一丛翠竹，只见月光洒在一块平整的青石上，一名白衣隐士正临溪抚琴，身旁一盏石灯散发出柔和的微光。

                    一曲终了，余韵仍在山谷间久久回荡。琴师上前拱手道：“刚才曲中先有登临绝顶之志，后有清泉奔涌之意，真是令人叹服。”

                    隐士微微一笑，抬眼望向来客：“山中弹琴十年，听过曲调的人不少，却难得遇见能听懂心境的知音。”那一夜，两人在竹影与溪声之间轮番弹奏，直到东方渐渐泛起微光。
                """.trimIndent()
            ),

            // HSK 6
            ArticleSeed(
                title = "深夜书局",
                englishTitle = "The Midnight Bookshop",
                author = "陆川",
                category = "Literary Story",
                hskLevel = 6,
                coverKey = "bookshop",
                body = """
                    城市深夜的细雨总让人脚步放慢。拐过一条寂静的小巷，木门上方挂着一盏微弱的灯笼，门牌上写着三个旧字：深夜书局。

                    推开门时，门上的铜铃发出一声清脆的响动。屋里弥漫着淡淡的墨香与旧书页特有的气息，高高的书架几乎碰到了天花板。

                    柜台后面，老板正借着柔和的灯光翻阅一本书。他抬头微笑，并不急着询问客人需要什么，仿佛每一位深夜走进来的读者，都只是来避一场短暂的雨。

                    我在角落找到一本泛黄的散文集，书页之间竟然夹着一片褪色的银杏叶，叶柄旁用毛笔写着一行小字：愿你在陌生的城市，依然保有阅读的宁静。

                    合上书时，窗外的雨声已经渐渐停止。原来有些陌生人的善意，会跨越岁月，在最安静的夜晚轻轻唤醒你心底的温暖。
                """.trimIndent()
            ),
            ArticleSeed(
                title = "故乡的石桥",
                englishTitle = "The Stone Bridge of Home",
                author = "陆川",
                category = "Literary Story",
                hskLevel = 6,
                coverKey = "stonebridge",
                body = """
                    离开家乡整整十年后，我在一个秋日的傍晚重新回到了河边。远处的群山依旧被薄雾环绕，夕阳把河面染成了一片温润的橘红。

                    村口那座单孔老石桥还静静地横跨在河上。桥栏上的石狮早已被风雨磨平了棱角，桥缝间垂下几缕深绿的青苔，岸边的枫树正红得热烈。

                    少年时期，这座石桥曾是我眼里通往外部世界的起点。每天清晨，卖菜的农人挑着担子从桥上匆匆走过，木轮车压过青石板，发出沉闷而熟悉的回响；傍晚时分，晚归的渔船从桥洞下轻轻滑过，炊烟沿着水面袅袅升起。

                    这些年我走过许多繁华的大都市，见过无数宏伟的钢铁大桥，车流昼夜不息，灯火彻夜通明。可每当在异乡感到疲惫时，脑海里浮现的，却始终是这座被河水倒映成圆环的老石桥。

                    暮色渐浓，桥头人家的窗户陆续亮起温暖的灯光。我独自站在桥心，听着脚下潺潺的流水声，忽然明白：故乡从来不是地图上的一个坐标，而是岁月流逝之后，依然替你保留着最初宁静的地方。
                """.trimIndent()
            )
        )

        return raw.mapIndexed { idx, seed ->
            val chars = PinyinUtils.countCjkChars(seed.body)
            ArticleEntity(
                title = seed.title,
                englishTitle = seed.englishTitle,
                author = seed.author,
                category = seed.category,
                hskLevel = seed.hskLevel,
                coverKey = seed.coverKey,
                body = seed.body,
                characterCount = chars,
                estimatedMinutes = PinyinUtils.estimateReadingMinutes(chars),
                scrollProgress = 0f,
                currentParagraphIndex = 0,
                isBookmarked = false,
                isImported = false,
                lastReadAt = 0L,
                createdAt = now - idx * 1000L
            )
        }
    }

    private data class ArticleSeed(
        val title: String,
        val englishTitle: String,
        val author: String,
        val category: String,
        val hskLevel: Int,
        val coverKey: String,
        val body: String
    )
}
