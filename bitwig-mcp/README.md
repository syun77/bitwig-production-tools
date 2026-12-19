# Bitwig MCP

Bitwig Studio で開いているプロジェクトを、MCP クライアントから読み取ったり編集したりするコントローラー拡張です。[March7-code の Bitwig MCP 0.20.0](https://github.com/March7-code/Bitwig-mcp/releases/tag/0.20.0) をベースに、アレンジャーのオーディオ編集、MIDI ファイルからのノート挿入・差し替え、プロジェクトの保存と履歴操作を組み込んでいます。拡張のソースはこのディレクトリの `src/` にあります。

## 現在の機能

### プロジェクトとトランスポート

| ツール | できること |
| --- | --- |
| `project_snapshot` | プロジェクト名、オーディオエンジンの状態、再生位置、テンポ、拍子、プロジェクトパラメーター、選択中のトラックやデバイスを確認する。 |
| `project_save` | 指定名とアクティブなプロジェクト名が一致する場合に、Bitwig の保存操作を呼び出す。 |
| `project_undo`、`project_redo` | 指定名と一致するプロジェクトで、Bitwig の編集履歴を1件戻す・やり直す。 |
| `transport_start`、`transport_stop` | 再生を開始・停止する。 |
| `transport_set_tempo`、`transport_set_time_signature` | BPM と拍子を設定する。 |

保存と履歴操作には、`project_snapshot` で取得した名前を `{"project_name":"プロジェクト名"}` の形で渡します。Undo／Redo は GUI での編集も含む共通履歴を操作し、対応する履歴が空なら `changed: false` を返します。保存の `save_requested: true` は操作の呼び出しを示します。初回保存ではダイアログが開くことがあります。ディスクへの保存は、必要に応じてプロジェクトファイルの更新や Bitwig の保存ログで確認してください。

### アレンジャー

| ツール | できること |
| --- | --- |
| `arrangement_get_cue_markers` | キューマーカーの名前と開始拍を取得する。 |
| `arrangement_get_audio_clips` | オーディオクリップの名前、開始・終了拍、フェード、素材パス、イベントのインデックスとストレッチ方式を取得する。トラックを指定して絞り込める。 |
| `arrangement_insert_audio_file` | 絶対パスの音声ファイルを指定トラック・開始拍に配置する。現在のプロジェクトテンポで長さを換算し、RAW モードで再生する。既存クリップと重なる配置は拒否する。 |
| `arrangement_set_audio_clip_fades` | クリップのフェードイン／アウトを四分音符単位で設定する。0 で解除する。 |
| `arrangement_crossfade_audio_clips` | 指定した左クリップの終端と、そこに隣接する右クリップの間で、Bitwig のクロスフェード操作を実行する。結果のフェード長は素材の余裕に依存する。 |
| `arrangement_set_audio_event` | イベント単位で固定ゲインとストレッチ方式を設定する。固定ゲインを設定すると、そのイベントのゲインエンベロープを置き換える。 |
| `arrangement_split_audio_clip` | 指定トラックのオーディオクリップを指定拍で分割する。既存の境界を指定すると `changed: false` を返す。 |
| `arrangement_bounce_audio_in_place` | 範囲が完全に一致する単一クリップをプリ FX でバウンスし、その位置で差し替える。結果に新しい WAV のパスを返す。 |
| `arrangement_get_note_clips` | MIDI クリップの一覧を取得し、指定クリップの元ノートを詳しく読む。ループの繰り返しは展開しない。 |
| `arrangement_import_midi_notes` | 標準 MIDI ファイルからノートを読み込み、指定トラック・開始拍に新しいノートクリップを置く。条件を指定して既存クリップの差し替えもできる。 |
| `arrangement_read_note_range` | 指定したトラックの小節範囲を読み、ノートを重ねて比較できるピアノロール画像と範囲情報を返す。 |

アレンジャーの `start_beat`、`end_beat`、`split_beat` は、0起点の四分音符単位です。たとえば4/4の44小節目は172拍です。アレンジャーのトラック番号はグループ行を含む0起点の順序で、`arrangement_get_audio_clips` や `arrangement_get_note_clips` から確認できます。

MIDI の挿入先はインストゥルメントまたはハイブリッドトラックです。絶対パスの `midi_path`、`track_index`、`start_beat` を指定します。PPQ の SMF 形式0・1に対応し、ノートの音程、位置、長さ、チャンネル、ベロシティを取り込みます。テンポ・拍子・CC は適用しません。既存クリップとの重複は通常拒否されます。`replace_clip_name` を指定すると、同じトラック・開始拍・名前のノートクリップ1つを差し替えられます。新しい MIDI が短い場合は元クリップの範囲を保持し、ほかのクリップと重なる場合は拒否します。

### Clip Launcher

| ツール | できること |
| --- | --- |
| `list_scenes`、`get_clips_in_scene` | シーンを一覧し、指定シーンのクリップとスロットを調べる。 |
| `scene_manage` | シーンの作成、挿入、改名、移動、複製、削除、起動を行う。 |
| `create_launcher_clip`、`launch_launcher_clip` | 指定スロットに空のクリップを作る、またはクリップを起動する。 |
| `note_read`、`note_add`、`note_delete`、`note_update`、`note_set_velocities` | 選択中の Launcher クリップ、またはトラックとシーンで指定したスロットのノートを読み取り・編集する。 |
| `arrangement_apply_launcher_scenes` | 複数の Launcher シーンにノートをまとめて書き込む。既定の `replace` は対象クリップを作り直し、`merge` は既存ノートを保持する。 |
| `scene_analyze_harmony` | 1シーン内の複数クリップを同じ時間軸に並べたピアノロール画像と、シーン・ループ情報を返す。 |

### トラック、デバイス、オートメーション

| ツール | できること |
| --- | --- |
| `list_tracks`、`get_track_details` | トラックを一覧し、指定トラックの状態や構成を調べる。 |
| `create_track` | インストゥルメント、オーディオ、FX トラックを作る。 |
| `instrument_search`、`instrument_load` | Bitwig のブラウザーでデバイス・プリセットを検索し、指定トラックに読み込む。 |
| `get_device_details`、`device_set_remote_controls` | デバイスの情報を読み、公開リモートコントロールを設定する。 |
| `automation_ramp_parameter` | リモートコントロール、トラック音量、パンを指定時間で変化させる。必要に応じてアレンジャーのオートメーション書き込みを有効にできる。 |

## ボーカルを採譜して配置する

1. `project_snapshot` でプロジェクト名、BPM、オーディオエンジンの状態を確認する。`arrangement_get_cue_markers` と `arrangement_get_audio_clips` で対象区間を照合する。
2. 必要な境界を `arrangement_split_audio_clip` で分割し、`arrangement_bounce_audio_in_place` に `track_index`、`start_beat`、`end_beat` を渡す。エラーやタイムアウトが返ってもバウンスが完了している場合があるため、再試行前に同じ範囲のクリップが参照する WAV を読み戻す。
3. バウンスした WAV を [NeuralNote CLI](../neuralnote-cli/README.md) の Voice で採譜する。一定テンポの区間ではプロジェクトの BPM を指定する。
4. `arrangement_import_midi_notes` で MIDI を対象トラックに置き、`arrangement_get_note_clips` で開始拍とノート数を照合する。`project_save` で保存を呼び出す。

## ビルドと導入

JDK 21 を用意し、このディレクトリで実行します。

```sh
./gradlew test bwextension
```

成果物は `build/extensions/BitwigMCP.bwextension` です。既存の拡張をバックアップしてから、`./gradlew installDevExtension` でビルドとインストールを行います。Bitwig Studio を再起動し、「設定 → コントローラー」でメーカー **March7-code**、製品 **Bitwig MCP Server** を追加して有効にします。MCP クライアントの既定の接続先は `http://localhost:61169/mcp` です。

アレンジャーの一部には Bitwig Studio 6.2 Beta 3 で確認した内部 API を使っています。Bitwig の更新後は検証用コピーで動作を確認してください。PNG を返す2ツールは `java.desktop` を必要とするため、同モジュールを含まない macOS 版 Bitwig の同梱 Java では利用できません。
