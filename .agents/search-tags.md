# プリセット・サンプル検索のタグ候補

日本語で音を探すときの共通語彙。英語名から日本語を引くには分類別の表を、擬音や「エモい」などの表現から探すには[日本語からの連想](#日本語からの連想)を使う。

[ジャンル](#ジャンル) / [感情](#感情) / [雰囲気](#雰囲気) / [世界観](#世界観)

[季節](#季節) / [時間帯](#時間帯) / [情景](#情景) / [時代](#時代) / [美的スタイル](#美的スタイル)

[音色](#音色) / [質感](#質感) / [空間](#空間) / [動き・発音](#動き・発音) / [エネルギー](#エネルギー)

## 読み方

- 分類キーと英語タグを組にして読む。例えば「明るい曲」は雰囲気の Bright、「高域が明るい音」は音色の Bright。同じ英語でも分類によって意味が変わる。
- 「夏の終わりを感じる、切なくてキラキラした、透明感のあるかわいいプラック」なら、役割は Pluck、季節は Late Summer、感情は Wistful、雰囲気は Cute、音色は Sparkling と Transparent。ジャンルは指定がなければ確定しない。
- 数値で表す場合の候補は、勢いを示す `energy`、感情の明暗を示す `valence`、覚醒度・興奮度を示す `arousal`（各 0〜100）。単音から推測した感情や情景は音響測定値と区別する。
- この文書は検索語の候補集。実際に指定できるジャンルと役割は `preset_recommend` の `action=list` で確認する。`audio_tags` は対応する測定タグの全一致条件なので、連想語をまとめて渡さない。詳しくは[プリセット検索](../bitwig-mcp/README.md#ai-エージェント向けの日本語プリセット検索)と[サンプル検索](../bitwig-mcp/tools/SAMPLE_SEARCH.md)を参照。

## 日本語からの連想

候補は文脈に合わせて選ぶ。「切ない」には Wistful が直接対応し、哀愁を強調するなら Melancholic、恋しさを強調するなら Longing も使える。

| 日本語 | 英語の候補 |
| --- | --- |
| エモい | Emotional, Nostalgic, Bittersweet |
| 切ない | Wistful, Melancholic, Longing |
| 儚い | Delicate, Ethereal, Fragile |
| 尊い | Precious, Heartwarming, Emotional |
| 泣きメロ | Emotional, Tearful, Melancholic |
| 青春感 | Youth, Fresh, Nostalgic |
| 夏の終わり | Late Summer, Bittersweet |
| 透明感 | Clear, Transparent, Airy |
| 疾走感 | Driving, Energetic, Fast |
| 浮遊感 | Floating, Dreamy, Ethereal |
| 多幸感 | Euphoric, Blissful |
| 清涼感 | Refreshing, Breezy, Clear |
| 抜け感 | Open, Airy, Light |
| おしゃれ | Stylish, Sophisticated |
| 大人っぽい | Mature, Elegant, Sophisticated |
| ゆるふわ | Soft, Fluffy, Gentle |
| ふわふわ | Fluffy, Airy, Floating |
| キラキラ | Sparkling, Shiny |
| きらびやか | Brilliant, Glittering |
| ぴこぴこ | Chiptune, Bleep, Digital |
| ぽこぽこ | Plucky, Round, Bubbly |
| ぷにぷに | Rubbery, Bouncy, Soft |
| もちもち | Soft, Round, Elastic |
| シャリシャリ | Bright, Thin, Noisy |
| ザラザラ | Gritty, Grainy, Rough |
| バキバキ | Hard, Punchy, Aggressive |
| ゴリゴリ | Heavy, Aggressive, Distorted |
| ブリブリ | Growling, Resonant, Fat |
| ドスドス | Heavy, Thumping |
| しっとり | Mellow, Gentle, Intimate |
| まったり | Relaxed, Mellow |
| ほのぼの | Cozy, Peaceful, Heartwarming |
| わちゃわちゃ | Playful, Busy, Chaotic |
| わくわく | Exciting, Adventurous |
| ゾクゾク | Thrilling, Intense |
| 闇かわいい | Dark, Cute, Gothic |
| ゆめかわいい | Dreamy, Cute, Pastel |
| かっこかわいい | Cool, Cute, Edgy |
| 中二病 | Dark, Dramatic, Epic |
| 厨二感 | Dark Fantasy, Edgy, Dramatic |
| 平成感 | Heisei, Retro, 90s, 2000s |
| 昭和感 | Showa, Vintage, Retro |

### 連想に使う補足語

分類別の表にない英語の意味を補う。

| 英語タグ | 日本語 |
| --- | --- |
| Delicate | 繊細な |
| Fragile | 壊れそうな |
| Precious | かけがえのない |
| Fast | 速い |
| Mature | 大人びた |
| Bleep | ピッという電子音 |
| Bubbly | 泡のように弾む |
| Rubbery | ゴムのように弾む |
| Elastic | 弾力のある |
| Growling | 唸るような |
| Resonant | 共鳴する |
| Thumping | ドスンと響く |
| Busy | 音数が多い |
| Thrilling | スリルのある |

## ジャンル

分類キーは `genre`。

### EDM・ダンスミュージック

| 英語タグ | 日本語 |
| --- | --- |
| EDM | EDM |
| House | ハウス |
| Deep House | ディープハウス |
| Progressive House | プログレッシブハウス |
| Future House | フューチャーハウス |
| Tropical House | トロピカルハウス |
| Tech House | テックハウス |
| Jazz House | ジャズハウス |
| French House | フレンチハウス |
| Electro House | エレクトロハウス |
| Bass House | ベースハウス |
| Big Room | ビッグルーム |
| Future Bass | フューチャーベース |
| Kawaii Future Bass | かわいいフューチャーベース |
| Melodic Bass | メロディックベース |
| Dubstep | ダブステップ |
| Melodic Dubstep | メロディックダブステップ |
| Drum and Bass | ドラムンベース |
| Liquid DnB | リキッドドラムンベース |
| Jungle | ジャングル |
| UK Garage | UKガラージ |
| Breakbeat | ブレイクビーツ |
| Trap | トラップ |
| Techno | テクノ |
| Melodic Techno | メロディックテクノ |
| Trance | トランス |
| Uplifting Trance | アップリフティングトランス |
| Progressive Trance | プログレッシブトランス |
| Psytrance | サイケデリックトランス |
| Hardstyle | ハードスタイル |
| Hardcore | ハードコア |
| Happy Hardcore | ハッピーハードコア |
| Electro Swing | エレクトロスウィング |
| Eurobeat | ユーロビート |
| Moombahton | ムーンバートン |

### ポップス・電子音楽

| 英語タグ | 日本語 |
| --- | --- |
| Pop | ポップ |
| J-Pop | J-POP |
| K-Pop | K-POP |
| City Pop | シティポップ |
| Anime Song | アニソン |
| Vocaloid | ボカロ |
| Idol Pop | アイドルポップ |
| Dance Pop | ダンスポップ |
| Synth Pop | シンセポップ |
| Electro Pop | エレクトロポップ |
| Dream Pop | ドリームポップ |
| Indie Pop | インディーポップ |
| Hyperpop | ハイパーポップ |
| Future Funk | フューチャーファンク |
| Synthwave | シンセウェーブ |
| Retrowave | レトロウェーブ |
| Vaporwave | ヴェイパーウェーブ |
| Chiptune | チップチューン |
| Glitch | グリッチ |
| IDM | IDM |
| Electronica | エレクトロニカ |

### チル・ヒップホップ・ブラックミュージック

| 英語タグ | 日本語 |
| --- | --- |
| Lo-Fi | ローファイ |
| Lo-Fi Hip Hop | ローファイヒップホップ |
| Chillhop | チルホップ |
| Chillout | チルアウト |
| Chillwave | チルウェーブ |
| Downtempo | ダウンテンポ |
| Ambient | アンビエント |
| New Age | ニューエイジ |
| Hip Hop | ヒップホップ |
| Boom Bap | ブーンバップ |
| Phonk | フォンク |
| R&B | R&B |
| Neo Soul | ネオソウル |
| Soul | ソウル |
| Funk | ファンク |
| Disco | ディスコ |
| Nu Disco | ニューディスコ |
| Gospel | ゴスペル |

### 生楽器・劇伴・その他

| 英語タグ | 日本語 |
| --- | --- |
| Jazz | ジャズ |
| Fusion | フュージョン |
| Swing | スウィング |
| Bossa Nova | ボサノバ |
| Latin | ラテン |
| Samba | サンバ |
| Reggae | レゲエ |
| Blues | ブルース |
| Rock | ロック |
| Pop Rock | ポップロック |
| Alternative | オルタナティブ |
| Metal | メタル |
| Acoustic | アコースティック |
| Folk | フォーク |
| Country | カントリー |
| Classical | クラシック |
| Orchestral | オーケストラ |
| Cinematic | 映画音楽・劇伴 |
| Trailer | 予告編音楽 |
| Game Music | ゲーム音楽 |
| Soundtrack | サウンドトラック |
| World | 民族音楽 |
| Japanese Traditional | 和風・和楽器 |
| Experimental | 実験音楽 |

## 感情

分類キーは `emotion`。

### ポジティブ

| 英語タグ | 日本語 |
| --- | --- |
| Happy | 幸せ |
| Joyful | 喜び |
| Cheerful | 陽気 |
| Fun | 楽しい |
| Playful | 遊び心 |
| Exciting | ワクワクする |
| Hopeful | 希望に満ちた |
| Optimistic | 前向き |
| Uplifting | 高揚感 |
| Euphoric | 多幸感 |
| Inspiring | 感動的・鼓舞する |
| Triumphant | 勝利感 |
| Confident | 自信に満ちた |
| Passionate | 情熱的 |
| Adventurous | 冒険心 |
| Refreshing | 爽快感 |
| Blissful | 至福感 |

### 切なさ・悲しみ

| 英語タグ | 日本語 |
| --- | --- |
| Sad | 悲しい |
| Melancholic | 哀愁・物悲しい |
| Bittersweet | 甘酸っぱい・ほろ苦い |
| Sentimental | 感傷的 |
| Nostalgic | 懐かしい |
| Lonely | 孤独・寂しい |
| Longing | 憧れ・恋しい |
| Wistful | 切ない・物思い |
| Heartbreaking | 胸が張り裂けるような |
| Emotional | エモい・感情的 |
| Tearful | 泣ける |
| Regretful | 後悔 |
| Desperate | 絶望的 |
| Sorrowful | 深い悲しみ |
| Yearning | 強く焦がれる |

### 癒やし・愛情

| 英語タグ | 日本語 |
| --- | --- |
| Calm | 落ち着いた |
| Peaceful | 平和な |
| Relaxing | リラックス |
| Soothing | 癒やされる |
| Comforting | 安心感 |
| Gentle | 優しい |
| Tender | 柔らかな愛情 |
| Romantic | ロマンチック |
| Loving | 愛情に満ちた |
| Heartwarming | 心温まる |
| Intimate | 親密な |
| Serene | 穏やかで静かな |
| Meditative | 瞑想的 |
| Carefree | のんびり・気楽 |

### 緊張・恐怖・怒り

| 英語タグ | 日本語 |
| --- | --- |
| Angry | 怒り |
| Aggressive | 攻撃的 |
| Furious | 激しい怒り |
| Rebellious | 反抗的 |
| Tense | 緊張感 |
| Anxious | 不安 |
| Suspenseful | ハラハラする |
| Fearful | 恐怖 |
| Scary | 怖い |
| Creepy | 不気味 |
| Disturbing | 不穏・心を乱す |
| Ominous | 不吉 |
| Menacing | 威圧的 |
| Frantic | 焦燥感 |
| Chaotic | 混沌とした |

## 雰囲気

分類キーは `mood`。

| 英語タグ | 日本語 |
| --- | --- |
| Cute | かわいい |
| Kawaii | カワイイ系 |
| Sweet | 甘い |
| Lovely | 愛らしい |
| Innocent | 純粋・無邪気 |
| Charming | 魅力的 |
| Quirky | 風変わり |
| Whimsical | おとぎ話のような |
| Funny | コミカル |
| Bouncy | 弾むような |
| Groovy | グルーヴィー |
| Funky | ファンキー |
| Jazzy | ジャジー |
| Chilled | チルい |
| Laid Back | ゆったりした |
| Mellow | メロウ |
| Cozy | 居心地のよい |
| Dreamy | 夢見心地 |
| Ethereal | 幻想的・空気のような |
| Magical | 魔法のような |
| Mysterious | ミステリアス |
| Mystical | 神秘的 |
| Enchanting | 魅惑的 |
| Hypnotic | 催眠的 |
| Psychedelic | サイケデリック |
| Surreal | 非現実的 |
| Floating | 浮遊感 |
| Airy | 空気感 |
| Fresh | フレッシュ |
| Breezy | 風通しのよい・軽快 |
| Bright | 明るい |
| Dark | 暗い |
| Moody | 陰影のある |
| Deep | 深みのある |
| Cool | クール |
| Stylish | おしゃれ |
| Elegant | 上品 |
| Sophisticated | 洗練された |
| Luxurious | 高級感 |
| Sexy | 色気のある |
| Serious | シリアス |
| Dramatic | ドラマチック |
| Epic | 壮大 |
| Majestic | 荘厳 |
| Heroic | 英雄的 |
| Powerful | 力強い |
| Massive | 重厚・巨大 |
| Intense | 強烈 |
| Energetic | エネルギッシュ |
| Wild | ワイルド |
| Edgy | 尖った |
| Gritty | 泥臭い・荒々しい |
| Underground | アンダーグラウンド |
| Minimal | ミニマル |
| Abstract | 抽象的 |

## 世界観

分類キーは `theme`。

### ファンタジー

| 英語タグ | 日本語 |
| --- | --- |
| Fantasy | ファンタジー |
| Fairy Tale | おとぎ話 |
| Fairy | 妖精 |
| Magic | 魔法 |
| Wizard | 魔法使い |
| Enchanted Forest | 魔法の森 |
| Medieval | 中世 |
| Celtic | ケルト風 |
| Ancient | 古代 |
| Mythology | 神話 |
| Oriental | 東洋風 |
| Japanese | 和風 |
| Shrine | 神社 |
| Spiritual | 精神的・霊的 |
| Sacred | 神聖 |
| Heavenly | 天国のような |
| Angelic | 天使のような |
| Celestial | 天上・天体 |
| Dark Fantasy | ダークファンタジー |
| Gothic | ゴシック |
| Dungeon | ダンジョン |
| Adventure | 冒険 |
| RPG | RPG風 |

### SF・未来

| 英語タグ | 日本語 |
| --- | --- |
| Sci-Fi | SF |
| Futuristic | 未来的 |
| Cyberpunk | サイバーパンク |
| Steampunk | スチームパンク |
| Cyber | 電脳世界 |
| Digital | デジタル |
| Virtual | 仮想世界 |
| Artificial | 人工的 |
| Robotic | ロボット風 |
| Mechanical | 機械的 |
| Industrial | 工業的 |
| High Tech | ハイテク |
| Neon | ネオン |
| Space | 宇宙 |
| Cosmic | 宇宙的 |
| Galactic | 銀河 |
| Alien | 未知の生命体 |
| Dystopian | ディストピア |
| Post Apocalyptic | 終末世界 |
| Matrix | デジタル空間 |

### 日常・都市

| 英語タグ | 日本語 |
| --- | --- |
| Urban | 都会的 |
| City Night | 夜の都会 |
| Night Drive | 夜のドライブ |
| Downtown | 繁華街 |
| Street | ストリート |
| Cafe | カフェ |
| Lounge | ラウンジ |
| Bar | バー |
| Club | クラブ |
| Party | パーティー |
| Festival | フェス |
| Carnival | カーニバル |
| School | 学校 |
| Youth | 青春 |
| Daily Life | 日常 |
| Bedroom | 自室・宅録感 |
| Travel | 旅 |
| Vacation | バカンス |
| Resort | リゾート |
| Luxury | 高級感 |

### アニメ・ゲーム

| 英語タグ | 日本語 |
| --- | --- |
| Anime | アニメ |
| Anime Opening | アニメOP |
| Anime Ending | アニメED |
| Magical Girl | 魔法少女 |
| Moe | 萌え系 |
| Denpa | 電波系 |
| Otaku | オタクカルチャー |
| Arcade | アーケード |
| Retro Game | レトロゲーム |
| Pixel Art | ドット絵 |
| 8-bit | ファミコン風 |
| 16-bit | 16bitゲーム風 |
| Action | アクション |
| Battle | 戦闘 |
| Boss Battle | ボス戦 |
| Victory | 勝利 |
| Exploration | 探索 |
| Puzzle | パズル |
| Racing | レース |
| Rhythm Game | 音ゲー |
| Visual Novel | ノベルゲーム |

### ホラー・サスペンス

| 英語タグ | 日本語 |
| --- | --- |
| Horror | ホラー |
| Thriller | スリラー |
| Haunted | 幽霊・心霊 |
| Nightmare | 悪夢 |
| Paranormal | 超常現象 |
| Monster | 怪物 |
| Demonic | 悪魔的 |
| Halloween | ハロウィン |
| Mystery | ミステリー |
| Crime | 犯罪・事件 |
| Detective | 探偵 |
| Noir | ノワール |
| Apocalypse | 終末 |

## 季節

分類キーは `season`。

| 英語タグ | 日本語 |
| --- | --- |
| Spring | 春 |
| Summer | 夏 |
| Autumn | 秋 |
| Winter | 冬 |
| Early Summer | 初夏 |
| Late Summer | 夏の終わり |
| Christmas | クリスマス |

## 時間帯

分類キーは `time`。

| 英語タグ | 日本語 |
| --- | --- |
| Dawn | 夜明け |
| Morning | 朝 |
| Daytime | 昼 |
| Afternoon | 午後 |
| Evening | 夕方 |
| Sunset | 夕焼け |
| Twilight | 黄昏 |
| Night | 夜 |
| Midnight | 真夜中 |
| Moonlight | 月明かり |
| Starlight | 星明かり |

## 情景

分類キーは `scene`。

| 英語タグ | 日本語 |
| --- | --- |
| Nature | 自然 |
| Ocean | 海 |
| Beach | ビーチ |
| Tropical | 南国 |
| Underwater | 水中 |
| Deep Sea | 深海 |
| Water | 水 |
| Forest | 森 |
| Jungle | 密林 |
| Mountain | 山 |
| Grassland | 草原 |
| Desert | 砂漠 |
| Sky | 空 |
| Clouds | 雲 |
| Blue Sky | 青空 |
| Sunshine | 日差し |
| Rain | 雨 |
| Storm | 嵐 |
| Snow | 雪 |
| Ice | 氷 |
| Wind | 風 |
| Fog | 霧 |
| Fire | 炎 |
| Flower | 花 |
| Cherry Blossom | 桜 |
| Stars | 星空 |
| Aurora | オーロラ |

## 時代

分類キーは `era`。

| 英語タグ | 日本語 |
| --- | --- |
| 60s | 60年代 |
| 70s | 70年代 |
| 80s | 80年代 |
| 90s | 90年代 |
| 2000s | 2000年代 |
| 2010s | 2010年代 |
| Y2K | 2000年前後の未来感 |
| Showa | 昭和風 |
| Heisei | 平成風 |

## 美的スタイル

分類キーは `aesthetic`。

| 英語タグ | 日本語 |
| --- | --- |
| Vintage | ヴィンテージ |
| Retro | レトロ |
| Old School | オールドスクール |
| Classic | クラシック・定番 |
| Modern | 現代的 |
| Contemporary | コンテンポラリー |
| Retro Futuristic | レトロフューチャー |
| Analog | アナログ |
| Digital | デジタル |
| Cassette | カセットテープ風 |
| Vinyl | レコード風 |
| VHS | VHS風 |
| Lo-Fi | ローファイ |
| Hi-Fi | ハイファイ |
| Retro Synth | レトロシンセ |
| Aesthetic | ビジュアル的な美意識を感じる |
| Pastel | パステルカラー風 |

## 音色

分類キーは `timbre`。

### 明るさ・温度感

| 英語タグ | 日本語 |
| --- | --- |
| Bright | 明るい |
| Dark | 暗い |
| Warm | 温かい |
| Cold | 冷たい |
| Hot | 熱い |
| Clear | クリア |
| Transparent | 透明感 |
| Shiny | 輝く |
| Sparkling | キラキラ |
| Shimmering | きらめく |
| Glittering | 細かく輝く |
| Brilliant | 華やか |
| Dull | くすんだ |
| Muted | 抑えた |
| Smoky | 煙がかった |
| Hazy | ぼんやりした |
| Icy | 氷のような |

### 太さ・重さ

| 英語タグ | 日本語 |
| --- | --- |
| Fat | 太い |
| Thick | 厚みのある |
| Thin | 細い |
| Heavy | 重い |
| Light | 軽い |
| Full | 充実した |
| Rich | 豊かな |
| Dense | 密度の高い |
| Hollow | 空洞感 |
| Solid | 芯のある |
| Deep | 深い |
| Massive | 巨大・重厚 |

## 質感

分類キーは `texture`。

| 英語タグ | 日本語 |
| --- | --- |
| Soft | 柔らかい |
| Hard | 硬い |
| Smooth | 滑らか |
| Silky | 絹のような |
| Creamy | まろやか |
| Fluffy | ふわふわ |
| Fuzzy | 毛羽立った |
| Round | 丸い |
| Sharp | 鋭い |
| Crisp | 歯切れのよい |
| Crunchy | ザクザク |
| Rough | 荒い |
| Grainy | 粒状感 |
| Gritty | ザラザラ |
| Dusty | 埃っぽい |
| Dirty | 汚れた |
| Clean | 澄んだ |
| Raw | 生々しい |
| Organic | 有機的 |
| Natural | 自然な |
| Synthetic | シンセ的 |
| Metallic | 金属的 |
| Wooden | 木質感 |
| Glassy | ガラスのような |
| Crystal | クリスタル感 |
| Watery | 水のような |
| Liquid | 液体的 |
| Rubber | ゴムのような |
| Plastic | プラスチック感 |
| Breathy | 息遣いのある |
| Airy | 空気感 |
| Noisy | ノイジー |

## 空間

分類キーは `space`。

| 英語タグ | 日本語 |
| --- | --- |
| Wide | 広がりのある |
| Narrow | 狭い |
| Spacious | 空間的 |
| Open | 開放的 |
| Tight | タイト |
| Loose | 緩い |
| Dry | ドライ |
| Wet | ウェット |
| Distant | 遠い |
| Close | 近い |
| Lush | 豊かに広がる |

## 動き・発音

分類キーは `motion`。

| 英語タグ | 日本語 |
| --- | --- |
| Punchy | パンチのある |
| Snappy | パキッとした |
| Clicky | カチッとした |
| Plucky | 弾くような |
| Percussive | 打楽器的 |
| Sustained | 持続する |
| Short | 短い |
| Long | 長い |
| Fast Attack | 立ち上がりが速い |
| Slow Attack | 立ち上がりが遅い |
| Short Release | 余韻が短い |
| Long Release | 余韻が長い |
| Evolving | 時間とともに変化する |
| Moving | 動きのある |
| Static | 静的 |
| Pulsing | 脈打つ |
| Rhythmic | リズミカル |
| Wobbling | うねる |
| Wavy | 波打つ |
| Swelling | 徐々に膨らむ |
| Gliding | 滑るような |
| Detuned | 音程が揺れた |
| Distorted | 歪んだ |
| Saturated | 飽和感のある |
| Glitchy | グリッチ感 |

## エネルギー

分類キーは `energy`。

| 英語タグ | 日本語 |
| --- | --- |
| Still | 静寂 |
| Calm | 穏やか |
| Gentle | 優しい |
| Relaxed | ゆったり |
| Laid Back | 力の抜けた |
| Moderate | 中程度 |
| Upbeat | 軽快 |
| Bouncy | 跳ねる |
| Lively | 活発 |
| Driving | 推進力 |
| Energetic | エネルギッシュ |
| Powerful | 力強い |
| Intense | 激しい |
| Explosive | 爆発的 |
| Extreme | 過激 |
| Frantic | 疾走感・慌ただしい |
| Building | 盛り上がっていく |
| Climactic | 最高潮 |
