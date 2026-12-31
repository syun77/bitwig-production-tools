# PHAZ6 0.8.0

[Dexed](https://github.com/asb2m10/dexed/tree/1ed57437e4b59d86940e64422ee7c8cb2142958a) の6オペレーターFM音源を使う macOS 用 VST3。音源と SYX 形式を維持し、製品情報、設定、音色フォルダ、画面のロゴを分離した。開発用メーカー名は PHAZ6 Audio、メーカーコードは PhAz、製品コードは Phz6、Bundle ID は audio.phaz6.synth。既存プロジェクトでの識別に使うためコードは維持する。

[Bitwig MCP 経由の音色操作](docs/bitwig-mcp.md) で、Codex から86項目の取得・変更計画（v0.5）、編集・復元（v0.6）、単音試聴・Bitwig プリセット保存（v0.7）、同梱33バンク・全1,056音色の検索・選択・選択前への復元（v0.8）ができる。

## FM LAB で音を作る

起動時は FM LAB。左上の EXPERT で従来の全パラメーター、CART、STORE、設定に切り替える。両画面は同じ音色を編集する。FM LAB の切替や学習テーマの選択だけでは音色は変化しない。

1. 上部でプリセットを選び、まず「B 今の音」を押す。次に「A 変調なし」を聴く。A は出力に直接つながる OP だけを残し、フィードバックを外した専用ボイス。A2 / A3 / A4 から比較音を選べる。試聴は約0.75秒で鍵盤を離し、余韻を含めて2秒で止まる。ホストのオーディオ処理が停止している間は発音しない。
2. 緑は出力に加わるキャリア、オレンジは他の OP を変調するモジュレーター。矢印は変調先を示す。ALGO 05 は OP2 → 1、4 → 3、6 → 5 の3組。ALGO 32 は全てキャリア。ALGO 変更は音色にも反映される。
3. OP 番号で下段の編集対象を選ぶ。各 OP の ON/OFF と LEVEL は上段で直接編集できる。RATIO の COARSE と FINE で周波数比を指定し、FIXED では固定周波数に切り替える。DETUNE は微調整。
4. エンベロープの R1〜4 は移動速度、L1〜4 は到達レベル。R が大きいほど速い。図の横幅は相対的な目安で、秒数ではない。右の波形とスペクトルは実出力の直近の有音区間を保持する。別の音を同時に鳴らすとその音も含む。
5. 「音色を再読込」は確認後に現在のバンクから選択スロットを読み直す。バンクへの書き込みは EXPERT の STORE を使う。Bitwig プロジェクトには編集中の値が保存される。

## プリセットの操作

- 上部の音色名または Browse presets でブラウザーを開く。閉じた状態で左右ボタンまたは音色名上のホイールを使うと、バンクをまたいで移動する。Random も全件から選ぶ。
- 左列はバンク、Favorites、Recent（直近32件）。中央列は音色名から推定したカテゴリ。Other は未分類。右列は音色名とバンク内の番号。検索は選択した条件内で音色名とバンク名を部分一致で絞り込む。全件検索には All banks と All categories を選ぶ。
- クリックまたは上下キーで即座に切り替え、ダブルクリック、Enter、Use preset、Done で確定。Esc または Cancel でブラウザーを開いた時の音色へ戻す。ブラウザーを閉じた状態の直接移動は即確定する。
- Preview は MIDI ノート60を約440 ms 鳴らす。Auto preview をオンにすると選択時に鳴る。検索入力中はスペースを文字として扱う。Star でお気に入りを切り替える。
- Cartridges 以下の標準 DX7 32音色バンク（4104バイト、チェックサム正常）を開くたびに検索する。Favorites.txt と Recent.txt は Cartridges の親にあり、バンク相対パスと音色番号で識別する。元の CART とドロップダウンも使用できる。

## ビルドと試聴

Git、CMake、Xcode Command Line Tools がある Mac で、このディレクトリから実行する。初回は外部ライブラリの取得にインターネット接続が必要。ソースとアセットはこのディレクトリに揃っている。依存の版と由来は [UPSTREAM.md](UPSTREAM.md) を参照。

```sh
./build.sh
```

実行した Mac の CPU 向けにビルドする。出力先は `build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3`。JUCE が moduleinfo.json を生成した後にローカル用のアドホック署名を行い、検証する。自動インストールは行わない。

Bitwig Studio のプラグイン検索場所に出力先の VST3 フォルダを追加し、PHAZ6 をインストゥルメントトラックに挿す。Dexed も入っている場合は別トラックに挿し、音色を変えて保存し、開き直してそれぞれの状態を確認する。通常の保存先は `~/Library/Application Support/PHAZ6 Audio/PHAZ6/`。設定は PHAZ6.xml、音色は Cartridges に保存する。

## 検証

macOS の Python 3.9 で確認。単音 MIDI で発音と有限値を確認し、別インスタンスでカットオフの保存値を検証する。

```sh
/usr/bin/python3 -m venv build/testenv
build/testenv/bin/pip install pedalboard==0.9.17 mido==1.3.3 numpy==2.0.2
build/testenv/bin/python tests/smoke.py
```

ビルド後に `./test-browser.sh` で JUCE エディターの回帰テストを実行する。テスト用ライブラリと画面キャプチャは `build/test-library` に置く。macOS ではプロセッサーの初期化時に実行ファイルから3階層上の隣にある PHAZ6 フォルダを探すため、テストでは `build/PHAZ6` を用意し、プロジェクト直下や通常の設定フォルダへの展開を避ける。

旧版と新版の VST3 は同じクラス ID を持つため、[比較テスト](tests/compare.py) は別々のプロセスに読み込む。旧版を第1引数に渡すと、新ビルドとのメタデータ（版番号を除く）、パラメーターの順序、旧版からの状態復元、単音の出力を照合する。第2引数で新版の場所も指定できる。

```sh
build/testenv/bin/python tests/compare.py "$HOME/Library/Audio/Plug-Ins/VST3/PHAZ6.vst3"
```

## 変更の管理

- [source](source) と [assets](assets) を直接編集する。学習画面は [FmLab.h](source/ui/FmLab.h)、プリセット操作は [PresetBrowser.h](source/ui/PresetBrowser.h)、エディターの組み立ては [PluginEditor.cpp](source/ui/PluginEditor.cpp)。
- ソースファイルの追加は [source/CMakeLists.txt](source/CMakeLists.txt)、埋め込み資材の追加は [assets/CMakeLists.txt](assets/CMakeLists.txt) に反映する。ビルド生成物と外部ライブラリの作業コピーは Git 管理外。
- DSP、保存形式、UI を変更したら `./build.sh`、`./test-browser.sh`、発音テストを実行する。意図した音の変更がある場合は比較テストの差分を確認する。

2026-12-31 に Dexed を改変。変更部分は [GPL v3](LICENSE) で提供する。上流の著作権表示を維持し、msfa は Apache 2.0、依存ライブラリは各ライセンスに従う。バイナリを配布する際は対応するソースとビルド手順も提供する。

### 旧版との比較

VST3 ホストで 0〜99 の整数パラメーターを比較するときは、設定値を整数 n に合わせて正規化値 n/99 を渡す。任意の小数を渡すと再読込時に整数段階に丸められるため、変更前と同じ意味の値でも生の小数が異なる。
