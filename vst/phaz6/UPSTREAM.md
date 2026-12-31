# PHAZ6 の由来と依存関係

2026-12-31 に [Dexed 1ed57437](https://github.com/asb2m10/dexed/tree/1ed57437e4b59d86940e64422ee7c8cb2142958a) を元に作った PHAZ6 0.4.0 の実装を取り込み、0.4.1 から直接管理する。Dexed のチェックアウトやパッチ生成は不要。

- [source](source) は製品のソース。Dexed の6オペレーター音源、旧 UI、SysEx、状態管理と、PHAZ6 の独自 ID・保存先、FM LAB、プリセットブラウザー、専用試聴ボイス、出力解析を含む。
- [assets](assets) は上記リビジョンの画像、編集素材、フォント、バンク、パッケージ用資材。0.4.1 への移行で内容は変更していない。
- 本体と変更部分のライセンスは [GPL v3](LICENSE)。[msfa](source/msfa) は [Music Synthesizer for Android](https://github.com/google/music-synthesizer-for-android) に由来し、Apache 2.0 の表示を維持する。各ファイルにある著作権表示と各依存元のライセンスを参照する。

## 外部ライブラリ

[libs/dependencies.lock](libs/dependencies.lock) の各行はディレクトリ名、コミット、取得元の順。JUCE、MTS-ESP、clap-juce-extensions、surgesynthteam_tuningui、tuning-library は [scripts/dependencies.sh](scripts/dependencies.sh) で個別に取得する。CLAP 本体とヘルパーは clap-juce-extensions の固定サブモジュールを使用する。親リポジトリへのサブモジュール登録は不要。

更新時はロックの対象行を変更し、対象ライブラリの既存ディレクトリを退避して再ビルドする。異なる HEAD は自動リセットしない。再現性確認には未編集の依存を使う。

## 上流からの取り込み

上流更新時は上記基準コミットから必要な変更だけを調べ、対象ソースに取り込む。FM LAB と EXPERT は同じパラメーターを使う。特にメーカーコード、製品コード、Bundle ID、パラメーターの ID と順序、状態形式を保ち、README の回帰テストで旧版と照合する。
