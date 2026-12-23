# Bitwig MCP で Spire を操作する

macOS の Bitwig Studio 6.2 Beta 3、Bitwig MCP 0.20.0 のローカル拡張、Spire CLAP 1.5.22 で確認した手順。導入後は稼働中の MCP の `tools/list` と [ツール仕様](../bitwig-mcp/README.md) を照合する。Bitwig や Spire のバージョンが変わった場合は、ライブラリへ一括反映する前に専用プロジェクトで1件を試す。

## Spire のプリセットを探す

- `spire_preset_list` に `library`（`factory`、`user`、`all`）と、必要に応じて `name`、`folder`、`limit`、`offset` を渡す。名前とフォルダーは部分一致。`next_offset` が空になるまで取得する。
- 一覧の取得元は `~/Library/Application Support/RevealSound/spire_config.json` の `workspace_dir` 配下にある `workspace.db`。SQLite を読み取り専用で開く。通常のプリセット一覧とお気に入り同期を区別する。同期対象は `vst_preset.is_favorite` で判定する。
- Nhato の Spire 側のフォルダーは `Nhato_Spire_Essentials`。Bitwig 側は My Library の `Presets/Spire/CLAP/Nhato Spire Essentials`。照合には所属フォルダーと元のファイル名を使う。

## Bitwig プリセットを作る・読み込む

- `plugin_preset_export` が処理する形式は `.fxp`、`.vstpreset`、`.h2p`。Spire の `.spf2` や CLAP の独自プリセット一覧はこのツールの対象外。Nhato の既存128件は Spire のネイティブ状態を Bitwig の CLAP プリセットへ格納して作成した。
- 既存の VST3 版から CLAP 版への変換候補は、Spire VST3 1.5.19、CLAP 1.5.22、Bitwig 6.2 Beta 3 の組み合わせで見つからなかった。新規の CLAP 版を扱うときは専用フォルダーを使い、元の VST3 版を保持する。
- 既存 `.bwpreset` をデバイス位置へ読み込むときは `device_manage` の `replace_preset` を使う。専用プロジェクトで `project_snapshot` と `device_chain_list` を照合して対象を確定する。音色状態を確認する場合は、エンジン有効時に `plugin_parameters` で読み戻す。Nhato の元 `.spf2` は各722パラメーターを照合できた。

## 試聴をレンダーし、測定結果を使う

1. 専用プロジェクトに楽器トラックを1本作り、試聴 MIDI を置く。デバイスチェーンは空にする。音色の種類に合わせて単音・コード等を使い分ける。トラック音量の固定 Hold ポイントで余裕を取り、ピークは実際の WAV から確認する。
2. `preset_audition` の `start` に `project_name`、`render_revision`、`cache_directory` と `items` を渡す。各項目の `start_beat`／`end_beat` はアレンジャー先頭が0、`note_off_seconds` は個別 WAV 先頭が0。レンダー対象の先頭から `pilot_count` 件までを試験出力し、`status` で検査結果と処理件数を読む。
3. 既存 WAV は同じ音色・試聴条件で作成済みと確認した場合に限り、初回に `existing_wav` で取り込む。キャッシュは音色本体と埋め込みリソースを照合するため、対応形式では説明やタグだけの変更で既存 WAV と測定 JSON を再利用できる。試聴 MIDI、テンポ、トラック設定、プラグイン環境を変えたら `render_revision` も更新する。旧キャッシュは元プリセットと照合できる場合に移行できる。説明更新前のバックアップが必要なら `legacy_preset_path` を渡す。
4. 日本語説明を作るときは、保存済み JSON の立ち上がり、帯域バランス、左右差、ノートオフ後の余韻を使う。`releaseReachesEnd` が真の場合は測定範囲の末尾まで続いたと記述する。個別に聴感を確認していない場合、測定結果として説明する。

Nhato は140 BPM、各16拍、44.1 kHz／24-bit ステレオで測定した。既存 WAV 128件のキャッシュ移行は再レンダー0件。説明だけを変更した試験は0件、音色を変えた試験は変更した1件だけ再レンダーされた。

## 説明だけを更新し、ブラウザーで確認する

- `preset_description_update` に `items` として既存ファイルの絶対 `preset_path` と `description` を渡す。必要なら `expected_description` で編集前の値を照合する。まず `preview` で適用可否を確認し、`apply` 後に説明、タグ、カテゴリー、作成者、音色状態を読み戻す。既存メタデータ領域に収まる更新を同じファイルに適用する。
- 同名が複数行あるときはディスク上のファイル数と `browser_panel_search` の表示件数を照合する。Nhato の既存重複は、対象フォルダーを索引外に一時退避して旧行が消えたことを確認し、同じ場所に戻す再索引で255行から128行に戻った。修復時は対象と既存 Favorites を事前に確認し、元のパスとお気に入りを復元・照合する。
- `browser_panel_search` は1回最大64件。全件照合では対象フォルダーをロケーションで指定し、分類名などで検索を分けて各名前が1回だけ現れることを確認する。索引ファイルに残る名前の文字列数で表示件数を判断しない。

## Spire のお気に入りを Bitwig に追加する

1. `spire_favorite_sync` に `action: "preview"`、完全一致の `spire_folder`、`library`（通常は `user`）、対応する CLAP `.bwpreset` のある絶対 `bitwig_directory` を渡す。
2. 全件が `ready` または `already_favorite`、かつ `blocked: false` であることを確認する。欠落・曖昧・Spire CLAP 以外のファイルがあれば、対応先を修正して再プレビューする。
3. 同じ引数で `action: "apply"` を実行する。Bitwig のネイティブ Favorites に不足分だけ追加する。再実行の追加件数が0になり、Favorites の対象フォルダーで各プリセットが1件ずつ出ることを確認する。

Nhato で25件を一意に照合して追加し、追加前の Favorites 491項目が維持されたことを確認した。
