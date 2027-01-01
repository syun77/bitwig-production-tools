# DENS8 の開発と互換性

[OB-Xf 598d372](https://github.com/surge-synthesizer/OB-Xf/tree/598d372983d97c372123e60842346015eb87af8e) をベースにした macOS 用 CLAP。ライセンスは [LICENSE](LICENSE) を参照。既存パラメーターの識別子を維持し、v0.5で4つのマクロノブとFXP・状態XMLの版付き追加要素を導入した。上流のプロジェクトを自動で置き換えない。

| 項目 | DENS8 |
|---|---|
| メーカー | PHAZ6 Audio |
| メーカー / 製品コード | PhAz / Dns8 |
| Bundle ID / CLAP ID | audio.phaz6.dens8 |
| macOS の標準ユーザー領域 | ~/Music/PHAZ6 Audio/DENS8 |
| 設定・音色・テーマ・MIDI | settings.xml、Patches、Themes、MIDI Mappings |

Music 側がなく Documents 側に同名の製品フォルダが既にある場合は後者を使う。DENS8_DOCUMENT_FOLDER はメーカー名より上のディレクトリを指定する。OBXF_DOCUMENT_FOLDER は参照しない。OB-Xf の設定は移行しない。

## ビルド

macOS で Xcode Command Line Tools、CMake、Git、rsync を用意し、このディレクトリで `./build.sh` を実行する。初回は上流が固定するサブモジュールを再帰取得し、依存ソースを libs 以下に配置する。デスクトップのプラグインは `OB-Xf_CLAP` だけをビルドする。

Release 出力は `ignore/dens8/OB-Xf_artefacts/Release/CLAP/DENS8.clap`。ファクトリー音色はバンドルの Contents/Resources/DENS8/Patches に同梱する。既定画面には内蔵ベクターテーマを使う。上流のインストーラーは使用しない。ビルド時にローカル署名を検証し、obxf-tests を実行する。プラグインのインストールは行わない。

## 動作確認

ビルド後に `../common/test-clap.sh dens8` を実行する。CMake のターゲット、署名、ファクトリー音色の一致、CLAP ID、パラメーターの公開、44.1 kHz と 48 kHz での MIDI 発音を確認する。`scripts/check_dens8.py` は旧 VST3 成果物専用のテスト。

## LAB の回帰確認

v0.6 はホスト ID、DSP、保存形式を維持する。ドラッグ元と座標変換は [MacroHandle.h](../common/MacroHandle.h) で PHAZ6 と共有し、各画面が対象領域を渡す。変更時は DENS8 の [LAB テスト](docs/analog-lab.md) と PHAZ6 の test-browser.sh を両方実行する。試聴ボタンのテストでは prepareToPlay 後に labPreview.mix を一度呼び、停止中のサンプルレートを渡してから LAB を開く。
