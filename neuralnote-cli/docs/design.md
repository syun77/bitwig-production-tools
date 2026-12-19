# NeuralNote CLI 仕様・設計

## 目的と初版の範囲

主用途は、録音済みのボーカルから歌唱ノートを採譜し、指定先に Standard MIDI File（SMF）を1本書き出すこと。複数楽器のミックスを楽器別に書き出す用途にはディレクトリ出力を用意する。Bitwig Studio では生成した MIDI をアレンジャートラックへ配置できる。音声のファイル先頭を全パートの時刻原点にする。

初版の実機対象は Apple Silicon の macOS。入力は PCM／IEEE float WAV、AIFF の PCM、FLAC を対象とする。Bitwig 上の素材はあらかじめ音声ファイルに書き出す。初版の対象はオフライン採譜、固定テンポでの配置、既存のインストゥルメント／ハイブリッドトラックへの取り込み。テンポマップ、クリップランチャー、トラック生成、楽器デバイス割り当て、リアルタイム入力、VST の UI 操作は将来の拡張とする。

## 構成

```text
音声ファイル → neuralnote transcribe → 単一 SMF ／ 楽器別 SMF ＋ manifest.json
                                               ↓
                                     MCP クライアント
                                               ↓
                                  Bitwig MCP → アレンジャー
```

| コンポーネント | 責務 |
| --- | --- |
| CLI | 引数検証、処理の実行、中断、終了コードと JSON の出力 |
| Audio | libsndfile でデコードし、チャンネル平均でモノラル化し、FFmpeg の libswresample で 16 kHz にリサンプル |
| Transcription | `muscriptor_ggml` をリンク。モデルロード、バックエンド選択、上流ノートの正規化 |
| Export | 秒から MIDI tick への変換、単一 SMF または楽器別成果物の公開 |
| MCP クライアント | CLI の実行、成果物と Bitwig トラックの対応づけ、配置と読戻し |

C++23 と CMake を採用し、実行ファイルと変換モジュールを同一プロセスに置く。推論は NeuralNote v2 と同じランタイムのライブラリ API を使う。プラグインのバイナリ、JUCE の UI、DAW ホスト、常駐サービスは依存関係から外す。MIDI 出力は SMF の限定したイベント集合を担う小さなエクスポータに閉じ込め、独立した SMF パーサーで読み戻す。JSON のシリアライズには既存ライブラリを使う。

比較基準は NeuralNote v2.2.1。対応する推論リビジョン `6edb16425d1d6b4c2a13f062659777066a2424c9` を CMake で固定した。前処理・後処理の比較は受け入れ検証で行う。使うライブラリとチェックポイントが同じでも、音声の前処理や区間分割の違いでノート結果は変わる。v2.2.1 の 200 ms の先頭パディングと無音処理にはエンジンの既定値を使う。エンジンは原点補正済みのノートを返す。[NeuralNote v2.2.1 のリリース](https://github.com/DamRsn/NeuralNote/releases/tag/v2.2.1) · [muscriptor.cpp の公開 API とビルド構成](https://github.com/DamRsn/muscriptor.cpp)

## CLI 契約

単一ファイル出力、楽器一覧、バージョン表示を実装済み。ディレクトリ出力は後続の実装対象。通常のボーカル変換は音声、BPM、採譜対象、保存先の4項目で実行する。

```bash
neuralnote transcribe ./vocal.wav --bpm 128 --instrument voice --output ./vocal.mid

neuralnote transcribe ./mix.wav \
  --model ./muscriptor-medium-f16.gguf \
  --device auto --bpm 128 --out-dir ./mix-midi
neuralnote instruments
neuralnote --version
```

- 入力パス、`--bpm`、出力先（`--output` または `--out-dir` のいずれか一方）は必須。BPM は有限の実数で 20〜300。BPM は利用者または MCP クライアントが指定する。Bitwig で元音声と同じ秒位置に配置するには、プロジェクトの固定 BPM を使う。
- `--output PATH.mid` は `--instrument NAME` を1件指定し、そのグループを1本の SMF にする。`voice` は上流の Voice グループに対応する。`neuralnote instruments` は固定した上流テーブルに対応する指定名と表示名を列挙する。未知の名前は推論の前に引数エラーとする。
- 楽器指定は推論時に上流 API に渡し、出力は指定グループのノートに限定する。Bitwig で演奏する音色は配置先のデバイスで選ぶ。NeuralNote v2 の手動の楽器指定と Voice グループに合わせる。[NeuralNote の操作手順](https://github.com/DamRsn/NeuralNote#usage) · [公式製品ページ](https://neuralnote.co/)
- `--out-dir DIR` は楽器を自動検出し、検出グループごとの MIDI とマニフェストを出力する。この経路では `--instrument` は指定しない。
- `--device auto|metal|cpu` の既定値は `auto`。初版では Metal が初期化できなければ CPU を使い、実際のバックエンドを記録する。明示指定したバックエンドの失敗と推論開始後の失敗はエラーを返す。
- `--model PATH` の明示指定を優先し、省略時は `~/Library/NeuralNote/models/muscriptor-medium-f16.gguf` を使う。NeuralNote v2 が取得済みの重みを共用できる。選んだローカル GGUF の対応形式を検証し、ファイルがなければ `MODEL_ERROR` と候補パスを返す。[上流のモデル格納先](https://github.com/DamRsn/NeuralNote#models-and-performance)音声のアップロードやモデルの自動取得は行わない。配布用の検証モデルはリビジョンとチェックサムを固定する。ディレクトリ出力のマニフェストにはモデルの SHA-256 を記録する。
- 入力は有限サンプルのモノラルまたはステレオ音声。ゼロフレーム・破損・非対応形式は入力エラー。初版は全サンプルを保持するため、運用上限を 10 分としてデコード前のヘッダー検査と読み込み中の両方で制限する。実機で処理時間とピークメモリを測定して更新する。
- 出力先は親ディレクトリが存在する新規パス。単一出力は隣接する一時ファイル、楽器別出力は隣接する一時ディレクトリに書き、同一ファイルシステム内の上書き禁止の移動で公開する。既存パスと競合したら失敗する。通常の失敗と処理中の中断では一時領域を片づける。公開が確定した処理は成功として扱う。
- 変換成功時の stdout は 1 行の JSON のみ。進捗と診断は依存ライブラリのログも含めて stderr。ノートがある場合の単一出力は `{"schema_version":1,"status":"ok","midi_path":"/absolute/path/vocal.mid","instrument":"voice","bpm":128,"device":"metal","note_count":32}`。単一出力の JSON には実際のバックエンドを示す `device` も含む。ノートが 0 件の単一出力はファイルを作らず、終了値 0 と `{"schema_version":1,"status":"no_notes","midi_path":null,"instrument":"voice","bpm":128,"device":"metal","note_count":0}` を返す。ディレクトリ出力は `{"schema_version":1,"status":"ok","manifest_path":"/absolute/path/mix-midi/manifest.json"}` を返す。変換失敗時は `{"schema_version":1,"status":"error","code":"MODEL_ERROR","message":"..."}`。エラー判定には `code` 又は終了値を使う。楽器一覧、ヘルプ、バージョン表示、強制終了は変換用 JSON 契約の対象外。

| 終了値 | エラーコード | 条件 |
| --- | --- | --- |
| 0 | — | 成功。検出ノートが 0 件のケースを含む |
| 2 | `INVALID_ARGUMENT` | 引数または BPM が不正 |
| 3 | `INPUT_ERROR` | 音声を読み込めない、または音声が仕様外 |
| 4 | `MODEL_ERROR` | モデルのロード失敗や非対応形式 |
| 5 | `INFERENCE_ERROR` | バックエンドまたは前処理・推論の実行失敗 |
| 6 | `OUTPUT_ERROR` | 出力先の競合や書き込み失敗 |
| 130 | `CANCELLED` | 公開確定前の SIGINT |

## MIDI の変換規則

- タイムラインの内部表現は入力先頭を原点とする秒。ノート範囲を音声の長さでクリップし、原点補正後に正の長さが残ったノートを採用する。ピッチは MIDI の 0〜127。同一グループに対して上流から複数の表記が来る場合は上流の楽器識別子で正規化する。
- 楽器グループごとに SMF Type 0、960 PPQ、単一チャンネル。各パートで先頭無音を保持する。ノートだけで配置を再現できるよう、楽器名・ドラム種別はマニフェストで伝え、音色は配置先で選ぶ。打楽器ファイルはチャンネル 10、その他はチャンネル 1。推論の公開ノート API にベロシティがないため、初版は 100 固定とする。
- 先頭にテンポメタイベントを置く。`tick = round(seconds × bpm / 60 × 960)` で開始・終了を個別に変換し、正のノートを最低 1 tick にする。同一ピッチの重複は、同一開始を最長の 1 件にまとめ、後続の開始で前の終了を切る。同 tick では Note Off を Note On より先にする。ノートを拍のグリッドに吸着する処理は行わない。
- ノートのないグループの MIDI は作らない。ディレクトリ出力で音声全体が 0 件なら `parts: []` とし、マニフェストだけを生成する。

## マニフェスト v1

ディレクトリ出力専用。数値はサンプル。楽器 ID は固定した上流テーブルの識別子を文字列化した値を使う。ID の辞書順でパートを並べ、ファイル名は配列順に `part-001.mid` から付番する。出力ディレクトリ内の相対ファイル名だけを保存する。tick 値とノート数は MIDI 用の正規化後に集計する。

```json
{
  "schema_version": 1,
  "audio_duration_seconds": 12.5,
  "engine_revision": "example-commit",
  "model_sha256": "0000000000000000000000000000000000000000000000000000000000000000",
  "device": "metal",
  "bpm": 128,
  "ppq": 960,
  "parts": [
    {
      "instrument_id": "0",
      "instrument_name": "Piano",
      "is_drum": false,
      "midi_file": "part-001.mid",
      "note_count": 32,
      "first_note_tick": 480,
      "last_note_end_tick": 24320
    }
  ]
}
```

## Bitwig MCP 連携

既存のローカル MCP クライアントが CLI をサブプロセスとして実行し、同じクライアントから既存の Bitwig MCP ツールを呼ぶ。CLI と MIDI を読む MCP 側のプロセスには、出力フォルダを同じ絶対パスで参照できる環境が必要。MCP サーバーの追加と既存サーバーの改修は初版の前提に含めない。

1. `project_snapshot` で対象プロジェクトと現在の BPM を取得し、固定テンポ区間であることを確認する。スナップショットは現在値の確認に用い、対象区間のテンポ一定は操作側で確認する。テンポが変化する区間で秒と一致する配置は初版対象外。
2. `list_tracks` で既存のトラックを確認し、単一出力では配置先を1トラック選ぶ。楽器別出力では各パートを別々のトラックに対応づける。どちらも配置原点となる `start_beat` を決める。トラックはゼロ始まり。開始位置は 4 分音符を単位とするゼロ始まりの絶対拍。小節番号や GUI 上の番号はそのまま渡さない。
3. プロジェクト BPM を `--bpm` に渡して変換する。単一出力は `status: "ok"` の `midi_path` を配置に使う。`no_notes` なら配置を終了する。ディレクトリ出力では、各 `midi_file` をマニフェストから解決し、同じ出力ディレクトリ内のファイルであることを確認する。0 パートなら配置は行わない。
4. 配置直前に対象プロジェクト、BPM、トラック対応を再確認する。`arrangement_get_note_clips` で既存のノートクリップを確認し、`arrangement_import_midi_notes({midi_path, track_index, start_beat})` をパートごとに直列で呼ぶ。重なりの最終判定は MCP の応答を使う。テンポや拍子の MIDI イベントは取り込まれず、固定 BPM の対応は生成済みの tick で決まる。
5. 配置結果をパートごとに記録し、`arrangement_get_note_clips` で開始位置とノート内容を読戻す。途中で失敗した場合は以後の書き込みを止め、配置済み・未配置・結果不明を報告する。タイムアウト時は読戻しで状態を確定してから未配置パートのみ再開する。結果不明のパートは自動で再送しない。

期待する Bitwig 上のノート開始は `start_beat + tick / ppq`。先頭無音が短縮されないこと、取り込み後のノート長・ピッチ・ベロシティ、クリップ境界の丸めと重複判定は実機で確認する。基準例は 120 BPM、元音声のノート開始 0.5 秒、配置原点 16 拍。生成時は 960 tick、Bitwig 上では 17 拍にノートが現れる。

## ライセンスと配布

`muscriptor.cpp` のコードは MIT。配布前に固定した依存一式のライセンスと同梱すべき告知を確認する。公式 GGUF 重みには CC BY-NC 4.0 とモデル配布元の NOTICE があるため、重みは CLI に同梱せず、利用条件に適合するモデルを利用者が用意する。商用利用条件の確認は配布と別に必要となる。[muscriptor.cpp](https://github.com/DamRsn/muscriptor.cpp#licences) · [GGUF モデルカードと利用条件](https://huggingface.co/DamRsn/muscriptor-gguf#licence)

## 実装順と受け入れ条件

| 段階 | 実装内容と完了条件 |
| --- | --- |
| 1. 推論の接続 | NeuralNote v2.2.1 の依存・前後処理をソースで確定する。固定した GGUF と短い WAV で CPU と Metal を動かし、バックエンド、ノート件数、時間、ピークメモリを記録する。 |
| 2. CLI と成果物 | ボーカル WAV を `--instrument voice --output vocal.mid` で変換し、指定パスに Voice の SMF が1本できることを確認する。無検出時は `no_notes` とファイル未作成を確認する。推論結果を差し替えられるモジュール境界を使い、複数楽器、無音、先頭無音、同音連打、打楽器、非対応入力を検証する。独立パーサーで SMF の PPQ、ノート tick、オン・オフの対応を照合する。出力競合、書き込み失敗、中断で未完成の成果物が公開されないことを確認する。 |
| 3. v2 との採譜比較 | 同じ重み・同じ入力・同じテンポの NeuralNote v2.2.1 のエクスポートと比較し、先頭のノート、無音部分、楽器割り当て、時刻の差を記録する。差分の原因、扱いと許容値を互換性の仕様として確定する。 |
| 4. Bitwig 実機検証 | 専用テストプロジェクトで既知の MIDI と採譜結果を取り込む。開始位置、ノート内容、打楽器、2 パート目の衝突、タイムアウト後の読戻しを確認する。MCP の応答、実際のクリップ境界と再開手順を記録する。 |

この設計の根拠には NeuralNote と muscriptor.cpp の公開資料、および利用可能な Bitwig MCP ツールの宣言を使用した。上流ソースで依存リビジョンと Voice 指定を照合した。プラグインとの採譜比較と Bitwig プロジェクトへの実際の書き込み・読戻しは後続の検証とする。
