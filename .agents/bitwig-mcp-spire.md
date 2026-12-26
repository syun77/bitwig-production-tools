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

## Factory Sounds の CLAP 保存検証

- Spire 1.5.22 では `/Library/Audio/Sounds/Banks/RevealSound/Spire/Factory Presets` に、読み取り専用の workspace.db で `vst_dir_tree.is_factory=1` の path と vst_preset.filename を連結すると全1,079件が存在した。
- 新規 Spire を device_preset_save で保存し、ZIP 内の .clap-preset の先頭30バイトを保持する。以降は末尾 NUL を除いた Base64 を復号し raw DEFLATE を展開する。初期状態で eq_band に小文字 nan が出たため置換対象を確認する。preset.params は plugin_parameters の PID 順725項目に .spf2 の parameters を名前で割り当てる。bend_wheel、osc_all_pt、lfo_all_rt と欠落時の mod_wheel は初期値を使う。preset_meta は元データの作者、バンク、タグ、アイコン等とファイル名の幹で更新する。
- 埋め込み .clap-preset の UUID は出力ごとに新規発行し本体参照と ZIP 項目名を揃える。初期状態と同じ UUID では初期値のまま、新規 UUID で復元できた。replace_preset の requested だけでは判定できない。BA Yellow Pills と LD Belgrano は全指定値が誤差 1e-6 以内で一致し、Bitwig 再保存後の preset と preset_meta も生成時と一致した。
- Factory Sounds の一括変換後は `preset_search` に `{"plugins":["Spire"],"format":"bwpreset","bank":"Factory Sounds"}` を渡す。初回登録1,079件の対応表はローカルの `~/.bitwig-mcp/spire-factory-sounds-map.json` に spire_id、source、preset_path、sha256 を保存した。説明更新等でハッシュが変わるため初回値として扱う。Bitwig 側の creator、comment、preset_category、tags と本体の文字列項目も設定し、元フォルダー9個を保持した。

## User Library の Acid PSY Trance

- workspace.db の is_factory=0、path 完全一致で照合した42件は全て722項目。Factory と同じ CLAP 保存手順を使用し、タグのうち最初の Bass、Lead、Synth、Pluck を分類に採用。元タグを保持した。対応表は `~/.bitwig-mcp/spire-acid-psy-trance-map.json`。検索は `{"plugins":["Spire"],"format":"bwpreset","bank":"Acid PSY Trance"}` を使う。

## User Library の Psytrance Fusion

- 64件とも先頭タグが音色分類で残りは空。先頭タグを Bitwig の分類にも設定した。対応表は `~/.bitwig-mcp/spire-psytrance-fusion-map.json`。検索は `{"plugins":["Spire"],"format":"bwpreset","bank":"Psytrance Fusion"}` を使う。

## User Library の Spire Trance Essentials

- Spire 側の Spire_Trance_Essentials_Vol_1 と Vol_2 に対応する保存版は CLAP/Spire Trance Essentials Vol.1（102件）と Vol.2（112件）。先頭タグを分類に使用。検索は format=bwpreset と bank に巻別の保存フォルダー名を指定する。ローカル対応表は ~/.bitwig-mcp/spire-trance-essentials-vol1-map.json と同 vol2-map.json。

## CLAP 全件のカテゴリ別試聴

- Category Auditions のコピーで 140 BPM、音量 Hold 0.38、既存の probe MIDI を使い、Sequence と Sequenced は arp に割り当てた。旧ローカル batch.py の inventory は1,633件固定のため、新しい対象は presets の相対パス Spire/CLAP/ から選ぶ。索引の測定値と WAV、プリセットの SHA-256 を照合する。旧測定を拡張した既存キャッシュでは acoustics は索引側にある。
- 30拍を越える延長には後続の打鍵がない場所に同じ MIDI を置き、打鍵とノートオフを照合して別 revision にする。類似検索の既定条件は tail64 などの独自 revision を通常版と同じグループにしない。今回 ARP Amalgama と ARP Fluidity Drops は延長出力で 0 dBFS に達し、20拍の正常版を使用した。releaseReachesEnd が真の余韻は下限値。

- 説明更新後は preset_index refresh により stamp が変わり、preset_previews.version が旧値のままだと検索結果から試聴が外れる。今回、更新前の索引と全ファイルを退避し、メタデータ領域以降のバイト一致、WAV の SHA-256、旧版との preview 一致、タグ・分類・デバイス・新説明を全件照合して対象行の version だけを新 stamp に揃えた。auditions.json の stamp も同期した。初回変換対応表と試聴キャッシュのファイル全体のハッシュは更新前の値なので、今後の音色照合では音色本体のダイジェストも確認する。

- 全ライブラリ同期では is_favorite=1 の行を is_factory と path で分け、Factory は CLAP/Factory Sounds 配下の同名フォルダー、User は巻名などの表記を対応させる。各プレビューの bitwig_path 集合が元の filename の拡張子を .bwpreset に置き換えた集合と一致することを確認し、ready のあるフォルダーのみ適用。11フォルダーで同期後の不足0を確認した。
