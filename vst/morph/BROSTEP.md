# MORPH の Brostep 向け拡張計画

最初のリリースでは、長い単音のまま「ア→ウ→ア」と発音する Growl と、同じステップ列から歯切れのよい Wobble と滑らかな Wobble を切り替えられる音色を作る。Bitwig で外部 FX を外した状態を評価の基準にする。以下は着手時の設計と検証条件。0.3.0 で母音フィルター、Step Glide、MCP の4項目を実装。操作と単体試験は [README](README.md) を参照。専用3音色を同梱し、Bitwig で各音色のレンダーと Hard Wobble のテンポ追従を確認。負荷測定は別途。

## 既存機能と使いどころ

調査対象は SocaLabs Wavetable の固定版 `841805a1e28a001f7531c777086463697ad4fd8e` と [MORPH の生成処理](processor.py)。下記のソース名は setup 後の `upstream/plugin/Source/` を基準とする。

| 確認箇所 | 現在できること | 今回補うこと |
| --- | --- | --- |
| Cfg.h、WavetableVoice.cpp | 2基のウェーブテーブル、ユニゾン、Sub、Noise。各音源をフィルターに通すか選択可能。LP・HP・BP・Notch を搭載 | 低音を残しながら複数の共鳴ピークを同時に動かす |
| Gin の gin_wtoscillators.h | Pos で波形を移動。Formant と Bend は読み出し位相を変形 | 独立した母音フィルターを追加。既存の変形も併用可能にする |
| PluginProcessor.cpp、Panels.h、Gin の gin_steplfo.h | 変調用 ENV と LFO が各3基、変調マトリクス、同期・再トリガー対応の2〜32点 Step LFO。各点の値を次の点まで保持 | 描画済みの点を滑らかにつなぐ |
| PluginProcessor.cpp の applyEffects 周辺 | Gate、Chorus、歪み、Delay、Reverb の順序変更。歪みにはクリップ、Bitcrusher、FireAmp、GrindAmp がある | まず既存の歪みで母音の明瞭さを比較する |

[build.sh](build.sh) は WavetablesFLAC/Growl の Growl 01〜18 とファクトリー XML を収録する。Flamedragonz の BS Growl Bass I は PWM 系2波形の Pos を LFO で、Formant を ENV で、フィルター周波数を別の LFO で動かす。II は別々の LFO で両 OSC の Pos を動かし、Noise も変調する。どちらも歪みを使う。波形追加より、これらの動きを少ない操作で調整できることを優先する。

## 実装順と完了条件

### 0　比較用の音色と互換性の基準を固定

- 進行中の PLUCK 共通化が統合された時点で、CLAP のパラメーター ID・順序・範囲・既定値と [controls.txt](controls.txt) の対応を記録する。MCP の操作対象はシンセ全機能の一部。README の31項目に固定しない。
- 140 BPM、MIDI 29 と 41、Velocity 100 で長音と短い連打を用意。BS Growl Bass I / II と、Growl 01 を単独で鳴らして同期 LFO で LP を開閉する音色を比較する。決定性のあるテストにはノイズとランダム位相を切った合成波形を使う。
- 旧版の保存状態とレンダーをローカルに残す。以降は同じ入力、同じ音量感で聴き比べる。共有テストには合成データだけを用いる。

### 1　Growl 用の母音フィルター

- 新規の VowelFilter.h に各声・左右独立の3本の並列バンドパスを実装する。A・I・U・E・O ごとに中心周波数と相対ゲインを持ち、隣接点の周波数を対数軸、ゲインを dB で補間する。最初は合成ノイズでピークを測り、実音で母音の区別がつくよう調整する。
- WavetableVoice.cpp の通常フィルター直後、preFilter を postFilter に加える前に挿入。通常フィルターが OFF でも母音処理を使えるようにする。既存の音源ルーティングを共有し、Sub を外すと両フィルターを迂回する。合流後の PLUCK、AMP、共通 FX は Sub にも作用する。
- 新設する Vowel Pos（0〜1）、Vowel Q（0.5〜12）、Vowel Mix（0〜100%、既定0）を変調先に登録。Mix がゼロで安定したら完全にバイパスする。位置・Q・Mix は短く平滑化し、中心周波数をサンプルレートの45%以下に制限。発音開始と声の再利用時に残留状態を消す。
- 完了条件は、合成信号の各ピークが設定値の±5%以内、Sub 単独の迂回時に差分ゼロ、LFO で A〜U を往復したときにクリックや発散がなく、同じ音程で母音の変化を聞き取れること。

### 2　Wobble 用の Step LFO 補間

- Step Glide（0〜100%、既定0）を追加。0 は従来処理を通す。各ステップの末尾で指定割合の時間を使って次の点へ移る。100% では全区間を使い、補間係数は smoothstep とする。最後は先頭へつなぐ。
- 既存の Step LFO の位相・長さ・点列を再利用する。PluginProcessor.cpp のモノ変調と WavetableVoice.cpp のポリ変調に同じ補間関数を適用する。既存の Beat は1ステップの長さとして維持する。UI は Panels.h の点列に補間曲線を重ねる。
- 完了条件は、2・8・32点、Glide 0・50・100%、再トリガー有無、テンポ変更、ループ境界で位相と出力を照合できること。140 BPM で8分音符ごとに高低を交互に置くと、4分音符で1往復する。Glide を変えても周期を維持する。

### 3　Bitwig 連携と音色の仕上げ

- 各段階で [processor.py](processor.py) からヘッダー、実装、Panels.h、layout.json を生成する。上流と build 内は直接編集しない。新規ヘッダーの検索先は [CMakeLists.txt](CMakeLists.txt) に追加。既存の列挙値と ID を保ち、新規4項目は末尾に追加する。旧状態を新音色の後に読み込んでも Mix と Glide が0に戻ることを確認する。
- controls.txt と Bitwig MCP の MORPH 定義・テストを同期。まず4項目の取得、変更、試聴、復元を対象にする。波形選択と変調配線は音源側で設定してプリセットに保存する。
- 新規音色を3つ作る。Talking Growl は Pos と母音を逆方向に、Hard Wobble は Glide 0 でカットオフを交互に、Liquid Wobble は同じ点列で Glide 100% と母音を動かす。Sub はフィルターから外す。保存・再読込後も配線と周期が一致することを確認する。

### 次期候補の判断

金属的な倍音が不足する場合は OSC2 → OSC1 の位相変調（PM）を次に試す。現状は OSC1 と OSC2 が順に同じバスへ加算されるため、OSC2 を独立バッファに先に描画し、OSC1 の波形読み出しにサンプル単位で渡す必要がある。深さ0の互換性、ユニゾン時の変調量、折り返し雑音と CPU を評価して採否を決める。

自由描画 LFO は点間隔を変える必要が残る場合、帯域別の歪み・圧縮は共通 FX で低音が崩れる場合に検討する。まず Bitwig 側で帯域分割した比較音を作り、内蔵する効果を確かめる。

## 各段階の回帰試験

1. リポジトリ直下で `vst/morph/build.sh` と `vst/common/test-clap.sh morph` を実行。新しい DSP の単体試験と旧状態復元試験を別途追加する。
2. 44.1/48/96 kHz、ブロック長 32/128/512、単音と8声で確認。無効時は同一環境の決定的な旧音色と差分ゼロ。有効時は非有限値、無音後の発振、音切れがないことを確認。処理中のメモリ確保を避け、変更前後の CPU 時間を記録する。
3. MCP 変更時は bitwig-mcp で `./gradlew test bwextension` を実行。検証用 Bitwig プロジェクトで旧プリセット、オートメーション、PLUCK 併用、4項目の変更と復元を確認する。
