# Prism XT

[Surge XT 1.3.4](https://github.com/surge-synthesizer/surge/tree/release_xt_1.3.4) をベースにした macOS 開発用 VST3。初期状態は専用の Prism Saw。設計と検証項目は [開発計画](PLAN.md) にまとめた。

## 音色の作り方

1. EASY の Load sound で Init または4ジャンルの音色を選ぶ。Size で厚み、Width で広がり、Density で芯と周辺の混ざり方を調整する。下段は6層の音量。
2. EXPERT の Saw で 1〜32 声と分布を選ぶ。Voices、Curve、Phase、Random は次の発音から反映する。MAIN は設定した声数、AIR と BODY は半数、CORE は中央の単音、SUB はサイン波、NOISE はノイズ。レイヤーごとに Attack と Release がある。
3. EASY の Motion を上げ、EXPERT の Motion で周期を選ぶ。T は三連。下部をドラッグすると Draw に切り替わり8点を補間する。Retrigger が Off ならホストの再生位置に同期する。
4. VARY で Output 以外のマクロを変化させる。A/B は直前の VARY または音色読込前の状態と往復する。比較用の一時記憶はエディターを閉じると消える。
5. SURGE で従来エンジンに切り替え、右下の PRISM XT で戻る。旧版の保存状態は従来エンジンで開く設計。切替時は発音を止める。Prism はメインのステレオ出力、ホストの MIDI ノート、ピッチベンドとサステインを使用。Surge の変調やパッチ選択は専用音源には作用しない。

下部の光線は設定の模式図。スペクトラム、左右の軌跡、相関は出力512サンプルから計算する。NOTES は鍵盤とペダルで保持中の音数。DSP は処理時間とブロック時間の比率の概算。Smart の Mono でモノ互換を確認できる。

## ビルド

Git、CMake、Xcode Command Line Tools を用意し、このディレクトリで実行する。

```sh
./setup.sh
./build.sh
```

初回は GitHub から固定リビジョンとサブモジュールを取得する。通常の再ビルドは `./build.sh` のみ。並列数は `JOBS=4 ./build.sh` のように指定できる。自動インストールは行わない。

## 開発メモ

- `surge/` は独立した Git 作業ツリー。親リポジトリは `prism.patch` に差分を保持する。既存ソースを変更したら `git -C surge diff HEAD -- src > prism.patch` で反映する。新規ファイルはこのコマンドだけでは含まれない。
- 製品名と識別子は `surge/src/surge-xt/CMakeLists.txt`、専用音源は `prism/`、従来のオシレーターは `surge/src/common/dsp/oscillators/` にある。
- macOS ではビルド時の `surge/resources/data` を参照するため、プロジェクト移動時は再構成が必要。ユーザーデータの既定先は Documents/Prism XT。上流の環境変数 SURGE_DATA_HOME があれば優先する。
- 上流のライセンスとクレジットは `surge/LICENSE` と `surge/AUTHORS` を参照。
- macOS SDK 15 以降で廃止されたウィンドウキャプチャー API を避けるため、`juce-macos.patch` を JUCE サブモジュールに適用する。取得範囲は NSView の内容。更新時は `git -C surge/libs/JUCE diff HEAD > juce-macos.patch` で保存する。
- 上流の CMake は FX と Standalone のターゲット定義も参照する。ビルド対象は `surge-xt_VST3` のみ。Apple Clang 21 では fmt の非推奨警告が出るため `SURGE_SKIP_WERROR=ON` を指定している。

出力先は `build/src/surge-xt/surge-xt_artefacts/Release/VST3/Prism XT.vst3`。

## Bitwig MCP

`python3 prism_mcp.py` は既存の Bitwig MCP に接続する独立した stdio サーバー。クライアント登録時は python3 とこのファイルの絶対パスを指定する。既存拡張の登録・設定は変更しない。

- 共通引数は project_name、track_index、device_index。インデックスは0起点。メインチェーンにある VST3 が対象。
- prism_get_state から PX で始まる正確な表示名を取得する。prism_set_macro、prism_set_unison、prism_set_layer、prism_set_motion は page、name、value を追加して停止中に1項目ずつ変更する。例は `{"project_name":"Test","track_index":0,"device_index":0,"page":"Easy","name":"PX Easy Size","value":0.6}`。値は0〜1。声数なら (声数−1)/31。変更後の照合失敗時は再取得する。
- prism_generate_variations は整数 seed で5候補を返す。prism_analyze はレイヤー設定と幅を要約する。オーディオの測定はプラグイン画面で行う。

## 検証

プロジェクト直下でビルド後に実行。最後のテストには pedalboard、numpy、mido が必要。

```sh
clang++ -std=c++17 -O2 -Wall -Wextra -Werror tests/dsp.cpp -o build/dsp && build/dsp
python3 tests/test_mcp.py
python3 tests/panel.py
python3 tests/host.py
```

パネル試験は macOS の CMake Makefiles のリンク設定を使用。描画結果は build/src/surge-xt/ の easy.png と motion.png。Prism の保存データは Controls::visit の順で末尾に格納するため、新しいパラメーターは末尾に追加する。
