# 作業進捗

## エージェントの作業ルール整備

- 状態：完了
- 目的：再利用できる知見を自動で蓄積し、セッションをまたいで作業を再開できるようにする。
- 変更ファイル：`AGENTS.md`、`WORK_PROGRESS.md`
- 検証：両ファイルの記載と作業ツリーの状態を確認。
- 未完了項目・ブロッカー・次の手順：なし。

## 開発方針の記録

- 状態：完了
- 目的：開発中の互換性、関連箇所の更新、コメント、リファクタリングの方針を後続セッションに引き継ぐ。
- 変更ファイル：`AGENTS.md`、`WORK_PROGRESS.md`
- 検証：`sed -n '1,15p' AGENTS.md` で方針を確認し、`git status --short` で作業ツリーの状態を確認した。
- 未完了項目・ブロッカー・次の手順：なし。

## NeuralNote CLI の仕様・設計

- 状態：設計完了
- 目的：NeuralNote v2 の Audio-to-MIDI 推論を CLI 化し、Bitwig MCP から配置できる構成を設計する。
- 完了済み：NeuralNote v2.2.1、muscriptor.cpp の公開 API、GGUF モデルカード、Bitwig MCP のツール宣言を調査。CLI 契約、楽器別 MIDI、マニフェスト、配置手順と部分失敗時の再開、実装順と受け入れ条件を決定した。
- 整理：BPM と stdout の契約、パートと配置先の一対一対応を見直して明文化した。
- 変更ファイル：`docs/design.md`、`README.md`、`AGENTS.md`、`WORK_PROGRESS.md`
- 検証：整理後に `git diff --check` が成功。Python で Markdown コードフェンス、文書内のローカルリンク、JSON 例とマニフェストの基本条件、120 BPM の tick・拍換算例を確認した。
- 未完了項目・次の手順：実装開始時に v2.2.1 の推論リビジョンと音声の前後処理をソースで照合し、macOS で CPU／Metal の推論を試す。その後、Bitwig 実機でクリップ境界、ノート内容と部分失敗からの再開を検証する。
- ブロッカー：設計に関してはなし。上流ソースのリビジョン照合は未実施（この環境から GitHub API への直接取得が DNS 解決に失敗）。実機検証は未実施。

## ボーカル中心の CLI 仕様

- 状態：設計更新完了
- 目的：入力音声、BPM、採譜対象楽器、MIDI 保存先で単一ファイルを作成する。
- 完了済み：既存設計を確認。公式 README と製品ページで採譜対象の指定と Voice グループを確認。
- 完了済み：単一ファイル経路の必須引数、Voice の推論時指定、モデル既定パス、無検出時の結果、Bitwig の直接取り込みを設計。楽器別出力も維持した。
- 整理：2つの出力経路の引数と結果を明文化し、README の例、連携手順、受け入れ条件を揃えた。
- 変更ファイル：`README.md`、`docs/design.md`、`AGENTS.md`、`WORK_PROGRESS.md`
- 検証：`git diff --check` が成功。Python で CLI 例の一致、JSON の解析と無検出時の出力、文書のコードフェンスと行末を確認した。
- 次の手順：固定リビジョンで Voice の指定 API を照合し、優先して単一 SMF の変換経路を実装・検証する。
- ブロッカー：設計更新に関してはなし。固定リビジョンのソース照合と実機検証は未実施。

## ボーカル単一 MIDI の実装

- 状態：依頼範囲の実装・検証完了
- 目的：音声、BPM、Voice、出力先を指定して SMF を1本生成し、指定 WAV を 143 BPM で検証する。
- 確認済み：`test/0 Lead Vocals_143bpm-bounce-4.wav` と NeuralNote の Medium GGUF がローカルに存在。macOS arm64、CMake、Clang、FFmpeg を確認。
- 変更ファイル：`WORK_PROGRESS.md`
- 次の手順：固定した上流ソースを取得し、音声前処理と楽器指定を確認する。

- 上流確認：NeuralNote v2.2.1 のサブモジュールは `6edb16425d1d6b4c2a13f062659777066a2424c9`。Voice は推論オプションで直接指定でき、先頭パディングと無音処理はエンジン既定値で適用される。WAV は 44.1 kHz ステレオ、約 13.43 秒。
- 構成：`CMakeLists.txt` で固定した推論と JSON を取り込む。リサンプルにはローカルの FFmpeg ライブラリ（libswresample）を利用する。
- 次の手順：依存をビルドし、単一ファイル出力を実装する。

- 実装：`src/main.cpp`、`src/audio.*`、`src/midi.*` に単一出力、音声デコード、推論、SMF と上書き防止を追加。依存ライブラリの CMake 設定とビルドは成功。
- 次の手順：CLI をビルドして実データから採譜し、SMF を独立に読み戻す。

- 実データ：Medium 既定モデルで CPU を使用し、指定 WAV から 143 BPM・Voice の MIDI を1本生成。JSON は `status: ok`、87 ノート。
- 初回のビルド失敗：対象 macOS の libc++ では浮動小数点版 `std::from_chars` が未提供であった。コマンドラインの標準 C ロケールで `std::strtod` に変更してビルド成功。
- 次の手順：構成と重複を整理し、README、独立 MIDI 読戻し、異常系、再ビルドを確認する。

- 整理・文書：変換、音声入力、MIDI 出力の責務を分離し、リサンプラの実装依存と Medium の既定値を README・設計書・作業ルールに反映した。
- 最終検証：`cmake --build build --parallel 8`、`git diff --check`、`file` が成功。ローカル依存は macOS 26.0 を対象にビルドされていたため、最終検証の CMake 設定でも同じデプロイ対象を指定した。独立した Python SMF 読戻しで format 0・960 PPQ・143 BPM 相当のテンポ値 419580 μs/拍・87 ノートのオン／オフ対応を確認。再変換はバイト一致。上書き拒否、無効 BPM／楽器、モデル未検出、無音時の `no_notes` も確認した。
- 変更ファイル：`.gitignore`、`CMakeLists.txt`、`src/` の CLI・音声・MIDI モジュール、`README.md`、`docs/design.md`、`AGENTS.md`、`WORK_PROGRESS.md`、出力の `test/0 Lead Vocals_143bpm-bounce-4.mid`。
- 未完了項目・次の手順：Metal での採譜、NeuralNote プラグインとの出力比較、Bitwig への取り込み、ディレクトリ出力は後続。依頼された単一ファイルの出力は完了。
- ブロッカー：依頼範囲についてはなし。

## Bitwig ツール集への移行

- 状態：作業中。
- 目的：NeuralNote CLI を bitwig-production-tools の既存構成に統合する。
- 確認済み：移行先には既存の未追跡ディレクトリ bitwig-mcp と macos がある。
- 変更ファイル：WORK_PROGRESS.md。
- ブロッカー：現時点でなし。
- 次の手順：移行先の構成と移行対象を確認する。

- 配置方針：既存のツール別構成に合わせて neuralnote-cli/ を追加し、ルート README に3つのツールを掲載する。検証用の WAV と MIDI も移行する。
- 次の手順：ソースと文書を移動し、移行先の CMake ビルドと採譜を検証する。
- 次の手順：ソースと文書を移動し、移行先の CMake ビルドと採譜を検証する。

- 移行済み：CLI ソース、CMake 設定、設計書、運用ルール、検証用データと進捗を移行先に配置した。元の README は移行先の案内に更新した。
- 次の手順：移行先で既存依存ソースを使って新規ビルドし、変換結果を比較する。

- 整理：ツールの README は移行先ルートから実行できる例に更新し、MCP への相対リンクを追加した。ローカル検証用の WAV・MIDI とビルド生成物を Git の対象外にした。
- 検証：Markdown の相対リンクと移行対象の配置、両リポジトリの `git diff --check`、移行先の `git check-ignore` が成功。CMake の新規設定が成功し、ビルドを実行中。
- 次の手順：ビルド完了後、既存 WAV を CPU で変換し、移行前の MIDI と比較する。

- 検証：固定リビジョンのローカル依存ソースを使い、移行先で `cmake -S . -B build` と `cmake --build build --parallel 8` が成功。CLI のバージョン表示と楽器一覧が動作した。143 BPM・Voice・CPU で 87 ノートを出力し、`cmp` で移行前とバイト一致。 `file` で SMF format 0・960 PPQ を確認した。
- 次の手順：移行元の再利用できないビルドディレクトリを一時退避し、最終状態を確認する。

- 状態：移行完了。
- 変更ファイル：移行先ルートの README、neuralnote-cli/ 以下の CMake 設定・ソース・設計書・README・AGENTS・進捗・Git 除外設定とローカル検証データ。移行元の README・進捗・Git 除外設定を更新した。
- 最終確認：移行先にビルド済み CLI があり、移行元に旧ソース・旧ビルドはない。旧ビルドは一時ディレクトリへ退避した。既存の bitwig-mcp/ と macos/ は維持した。
- 未完了項目・ブロッカー・次の手順：移行に関してはなし。Bitwig 実機への MIDI 取り込みと Metal 推論は別途検証。
