# Bitwig MIDI Copy Tools

Bitwig Studio のアレンジャー MIDI クリップを Synthesizer V Studio 2 Pro へ転送します。
常駐 Lua と Bitwig MCP を使う方法、クリップボードを使う方法があります。

対象構成は、Bitwig Studio内で動作する通常のSynthesizer V Studio 2 Pro
VST3プラグインです。貼り付けるたびに新しいノートグループを作成し、既存の
歌詞や調声済みグループには触れません。

以下の相対パスとコマンドは、この `midi-copy/` ディレクトリを起点とします。

## 常駐 Lua で転送する（macOS、通常の VST3）

Bitwig MCP が動作中の環境で、付属 Python クライアントからアレンジャーのノートを取得します。
Bitwig 拡張の再ビルドとクリップボード操作は不要です。

1. 更新時は先に旧セッションを停止します。`midi-copy/` で `python3 bridge/sv2.py install` を実行すると、共通の Lua から手動版 `BitwigReceiver.lua` と自動版 `BitwigReceiverPanel.lua` を生成します。
2. SV2 内のトラックは歌声トラック1本にします。導入直後は「スクリプト」→「再スキャン」を実行し、右側のロボットのアイコンでスクリプトパネルを表示します。表示設定をオンにしたままエディターを閉じてください。次回から Bitwig でプロジェクトのオーディオエンジンを有効にすると、各 SV2 のパネル初期化時に受信が始まります。SidePanelSection は SV2 2.1.2 以降で使用できます。
3. `python3 bridge/sv2.py list` または MCP の `synthv_list` で応答先を確認します。ID は起動ごとに変わります。一覧の順番はトラック順とは限りません。複数台が同時に起動した場合は、各パネルの `Connected` または `Active` に続く先頭12桁を一覧の完全な ID と照合してください。
4. Bitwig の再生を停止し、下の例の ID と番号を置き換えて実行します。番号は `arrangement_get_note_clips` のグループ行を含むトラック番号とクリップ番号です。いずれも 0 起点です。

```sh
python3 ../bitwig-mcp/tools/bitwig-mcp.py call arrangement_get_note_clips '{}'
SESSION=ここに受信先ID
python3 bridge/sv2.py ping "$SESSION"
# 空き位置に試験転送し、読み戻した直後に試験グループを撤去
python3 bridge/sv2.py probe "$SESSION" --track 1 --clip 0 --beat 32
# 元のアレンジャー位置に追加して残す
python3 bridge/sv2.py send "$SESSION" --track 1 --clip 0
# 受信終了
python3 bridge/sv2.py stop "$SESSION"
```

`--beat` は 0 起点の四分音符単位です。省略すると元の開始拍を使います。
単音で最大 2000 ノート、ループなし、再生開始オフセット 0、全ノートがクリップ内に収まる場合に対応します。
音程、開始位置、長さを照合します。歌詞は仮の「la」で、ベロシティや CC、テンポ、拍子は反映しません。
既存ノートが転送区間にある場合は拒否します。自動保存はしません。
`probe` も実際に編集するため、変更フラグや Undo 履歴に影響する場合があります。

通信は `~/.bitwig-mcp/sv2/` のセッション別ファイルを使い、Lua が 250 ms ごとに確認します。
応答がない場合は再送前に配置状況と `list` を確認してください。受信開始にはパネル初期化から1〜2秒かかります。
パネル非表示時や停止後は「スクリプト」→「Bitwig MIDI Copy」→「Bitwig MIDI Receiver」で手動起動できます。
起動済みの場合は主グループの UUID をキーに既存受信側の応答を確認し、二重起動を防ぎます。
手動起動後は `list` で使用中の ID を確認します。自動起動を無効にするには、次回の読み込み前にスクリプトパネルを非表示にします。稼働中の受信を終了する場合は `stop` を使います。
動作確認は SV2 2.3.1 の通常 VST3 で行いました。

## 歌詞を MCP で編集する

歌詞対応版の Bitwig MCP 拡張と、この手順で導入する Bitwig MIDI Receiver v7（通信形式 v2） を使います。
自動または手動で起動し、`synthv_list` でセッションを確認します。初回に `synthv_bind` で Bitwig のトラック UUID を SV2 に登録し、「ホスト内に保存」で Bitwig プロジェクトを保存すると、以後は MCP の歌詞操作でトラック名を指定できます。
[歌詞取得・設定・コピーの引数と操作例](../bitwig-mcp/README.md#synthesizer-v-studio-2-の歌詞編集macos) を参照してください。

`synthv_copy_lyrics` に `sync_rhythm:true` を指定すると、コーラスの音程を保ち、歌詞・開始位置・音長を転送元に合わせます。音数が足りないときは分割します。プレビュー後に同じ指定と `preview_token`、`dry_run:false` で適用します。模擬試験は `lua tests/rhythm.lua` です。

## 調声とバックアップ

Receiver v7 と更新版 MCP の [synthv_tuning](../bitwig-mcp/README.md#synthesizer-v-の調声と復元) でノート属性、音素ごとの発音、調声カーブを扱えます。編集と復元には事前プレビューが必要です。適用前の値はローカルに自動退避します。模擬試験は `midi-copy/` で `lua tests/tuning.lua` を実行します。

## AI リテイク

v5 で単音・区間の [synthv_retake](../bitwig-mcp/README.md#synthesizer-v-の-ai-リテイク) に対応します。種類の指定がなければピッチ・タイミング・声色をすべて生成します。受信処理の模擬試験は `midi-copy/` で `lua tests/retake.lua` を実行します。

## クリップボード転送の流れ

1. BitwigでArrangerのMIDIクリップを1つ選択します。
2. `python3 bridge/copy_from_bitwig.py`を実行します。
3. Synthesizer Vプラグインを開き、転送先トラックをピアノロールに表示します。
4. Synthesizer Vのスクリプト一覧から「Bitwig MIDIを貼り付け」を実行します。

貼り付け位置は、Synthesizer Vプラグインの現在の再生カーソル位置です。
Bitwig Controller APIからArrangerクリップの絶対配置位置を取得できないため、
絶対位置モードは提供していません。

## インストール

### 1. Bitwig Controllerスクリプト

`bitwig/BitwigMidiCopy.control.js`を次へコピーします。

```text
~/Documents/Bitwig Studio/Controller Scripts/BitwigMidiCopy/
```

Bitwigを再起動し、Settings > Controllersで
`Community / Bitwig MIDI Copy`を手動追加してください。MIDIポートは不要です。

### 2. Synthesizer Vスクリプト

次の2ファイルをコピーします。

- `synthv/PasteBitwigMidi.js`
- `synthv/CopySelectedLyrics.js`

```text
~/Library/Application Support/Dreamtonics/Synthesizer V Studio 2/scripts/
```

Synthesizer Vのスクリプトメニューを再読み込みし、任意のショートカットを
「Bitwig MIDIを貼り付け」と「選択ノートの歌詞をコピー」に割り当てます。

### 選択ノートの歌詞をコピー

Synthesizer Vのピアノロールでノートを選択し、スクリプト一覧から
「選択ノートの歌詞をコピー」を実行します。選択ノートは開始位置順に並べられ、
各ノートの歌詞が半角スペース区切りでOSクリップボードへコピーされます。

```text
きょ う は いい てん き
```

同じ開始位置に複数のノートがある場合は、選択された順序を維持します。
ノートが選択されていない場合は何もコピーせず、メッセージを表示します。

### 3. Bitwig側コピーのショートカット

Bitwig Controller APIは拡張独自のキーボードコマンドを登録できません。
macOSのショートカット、Automatorのクイックアクション、ランチャーなどから、
次を実行するショートカットを作成してください。

```sh
python3 /absolute/path/to/bitwig-production-tools/midi-copy/bridge/copy_from_bitwig.py
```

既存のショートカットを使う場合は、実行コマンドのパスを移行先に更新してください。
成功するとJSONがクリップボードへ入り、Bitwigに通知が表示されます。

## MVPの制限

- 1回に転送できるのは、選択中のArranger MIDIクリップ1つです。
- 読み取り範囲はクリップ先頭から約68.27拍です。
- ノート開始位置の解像度は1/240拍です。長さはBitwigが返す値を保持します。
- ループ反復は展開しません。Controller APIが公開する元クリップのノートだけを転送します。
- クリップ名はController APIから取得できないため、グループ名は`Bitwig MIDI`です。
- VelocityはJSONに保持しますが、Synthesizer VのNote APIに対応プロパティがないため音符には適用しません。
- MIDI CC、ピッチベンド、歌詞、ノート表現は転送しません。

## 開発・検証

```sh
python3 -m unittest discover -s tests -v
```

実機確認手順は[docs/manual-test.md](docs/manual-test.md)を参照してください。
