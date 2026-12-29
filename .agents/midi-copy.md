# MIDI コピーの開発ガイド

- `midi-copy/` をテストの実行起点とする。テストでは Python の標準ライブラリのみを使う。実機確認は [手動検証手順](../midi-copy/docs/manual-test.md) に従う。
- 仕様変更時は、Bitwig の送信側、macOS ブリッジ、Synthesizer V の受信側、テスト、文書を揃える。既存仕様との互換性は要件に含めない。変更後は重複や不要な処理を見直し、関連する検証を再実行する。

## Verified development environment and API constraints

- The locally installed Bitwig Studio 6.0.11 Controller API documentation is at `/Applications/Bitwig Studio.app/Contents/Resources/Documentation/control-surface/api/`.
- Bitwig Controller extensions can follow the selected Arranger clip with `createArrangerCursorClip(...)` and inspect notes through the finite step grid (`NoteStep`), but the API does not expose a way to register an extension-defined command in Bitwig's keyboard-shortcut list.
- The Controller API does not expose an Arranger clip's absolute timeline position through `Clip`/`CursorClip`; do not claim that absolute-position transfer is available without a separate, verified source for that position.
- Synthesizer V Studio 2's script runtime is ECMAScript 5.1. Keep delivered Synthesizer V scripts ES5-compatible.
- Synthesizer V scripts can read selected piano-roll notes with `SV.getMainEditor().getSelection().getSelectedNotes()`, read lyrics with `Note.getLyrics()`, and write text to the OS clipboard with `SV.setHostClipboard(...)`.
- Run the repository's automated checks with `python3 -m unittest discover -s tests -v`; use JXA only as a local syntax parser for JavaScript because host API behavior still requires manual testing in Bitwig and Synthesizer V.

## VOCALOID integration constraints

- Yamaha's [VOCALOID6 FAQ](https://www.vocaloid.com/en/support/faq/614) confirms that custom Job Plug-ins are unsupported. VOCALOID6.4 and later provide a built-in [Extract Lyrics command](https://www.vocaloid.com/learn/ln6213/) for selected notes in the Musical Editor. For Bitwig-to-VOCALOID6 note transfer, SMF import is a documented entry point. The Synthesizer V clipboard JSON has no documented VOCALOID6 consumer.

## ARA integration constraints

- [Bitwig Studio 6.2 ARA 2](https://www.bitwig.com/whats-new/#advanced-editing-with-ara-2) applies ARA plug-ins to Arranger audio clips. The documented integration does not expose the selected Arranger note clip for direct transfer to Synthesizer V Studio 2 Pro. [Dreamtonics documents](https://sv2.docs.dreamtonics.com/en/audio-setup) ARA Bridge Mode for host synchronization and Full ARA Mode for audio-clip integration.

## Bitwig 6.2 Controller API constraints

- [Bitwig 6.2 Beta 1 Controller API 26](https://downloads.bitwig.com/6.2%20Beta%201/Release-Notes-6.2-Beta-1.html#controller-api-additions) adds `NoteStep.offset()` for recovering note timing relative to the grid. API 26 assigns notes to the nearest step, so validate same-pitch notes sharing a step and notes near scan-window boundaries before increasing the step size.
- The 6.2 Beta 1 Controller API additions do not list an OS clipboard writer for arbitrary text. The MIDI-copy script hands JSON to the macOS bridge, which writes it with `/usr/bin/pbcopy`.

## Synthesizer V 2 の歌詞入力

- MCP の MidiCopy.Note に歌詞欄はなく、PasteBitwigMidi.js は新規ノートに setLyrics("la") を設定し、最後にグループを選択する。[標準の歌詞一括入力](https://sv2.docs.dreamtonics.com/ja/enter-notes)はグループ内の対象ノートを選択して右クリックする。

## SV2 の外部連携

- [公式スクリプト仕様](https://resource.dreamtonics.com/scripting/) は JS ES5.1 と Lua 5.4、SV.setTimeout による待機に対応。[SV2 の Lua ファイル通信例](https://qiita.com/claudecat/items/9212b7b2dfb4c8afce09)は Windows。macOS 通常 VST3 2.3.1 でも Lua の io.open、os.time、SV:setTimeout を実機確認済み。MidiCopy の startBeat はクリップ内部の再生開始位置であり、配置拍は別途照合する。

- macOS の通常 VST3 2.3.1 で、動的生成した一時 JS を scripts に配置し、再スキャン後に実行できた。新規 NoteGroupReference の setTimeOffset にアレンジャー開始拍 × SV.QUARTER を指定し、追加後にトラックから参照を再取得して位置と各ノートの音程・開始・長さを照合した。検証対象はループなし、開始オフセット0。

- [公式の SidePanelSection](https://resource.dreamtonics.com/scripting/tutorial-Custom%20Side%20Panel%20Sections.html) は 2.1.2 以降の常設 UI。VST3 読込時の自動実行や非表示時のタイマー継続は明記されていない。通常スクリプトの BitwigReceiver.lua は一度起動すれば通常 VST3 のエディターを閉じても動作した。


- [常駐受信の実機検証](../midi-copy/README.md) では、対象ウィンドウを閉じたまま ping、空き位置への probe、既存ノートとの重複拒否を確認。probe は作成グループの UUID に一致するライブラリ項目だけを Project:removeNoteGroup で削除し、トラック参照数とライブラリ数が元に戻ることを確認する。セッションは受信先ごとに起動前後の list で照合する。

- 通常 VST3 の Lua で各参照の getTimeOffset とノートの getOnset を加算し、指定範囲の歌詞だけを setLyrics で変更できた。参照共有・変更前データを照合し、newUndoRecord 後に反映、歌詞・開始・長さ・音程・音素を読み戻す。

- BitwigReceiver.lua v2 のセッション別ファイルは Java FileChannel.tryLock と Python fcntl.lockf で排他。MCP 側は受信先の起動順を推定しない。通常 VST3 2.3.1 の2インスタンスを同時起動し、両エディターを閉じて歌詞の転送と再取得を確認した。

- SV2 2.3.1 通常 VST3 で SidePanelSection の getSidePanelSectionState から読み取り専用受信を開始する実験。Bitwig のオーディオエンジン有効化時、SV2 のスクリプトパネル表示設定がオンならエディターを開かず3台とも受信、オフなら getClientInfo のみで0台。オン→オフで再現。パネル初期化は複数回呼ばれ得るため起動済み判定を置く。正式版 v3 は install でパネル版と手動版を共通テンプレートから生成する。オンの状態でエディターを閉じる。停止後はメニューから手動で再開できる。


- 自動起動と手動起動の併用では主グループ UUID ごとに既存受信の応答を確認する。2.3.1 実機で自動受信中に手動起動しても ID が増えず、停止後の手動再開で新しい ID が応答した。UUID とセッションは再読み込み時に変わり得る。未登録の自動起動先はパネルの先頭12桁と synthv_list を照合し、同じノート構成だけで転送先を特定しない。

- [SV.getHostInfo](https://resource.dreamtonics.com/scripting/SV.html) の公開項目に DAW のトラック名・ID はない。[ScriptableNestedObject](https://resource.dreamtonics.com/scripting/ScriptableNestedObject.html) の保存データは複製時にも引き継がれるため、対応付けに利用する場合は重複を検出する。通常 VST3 2.3.1 では「ホスト内に保存」で Project:setScriptData の登録が Bitwig 再起動後も復元された。外部保存では projectPath を参照するため、同じ .svp を共有したまま別々の UUID を保存しない。
- Receiver v5 のリテイクは Note:getRetakes() の generateTake(タイミング, ピッチ, 声色) を使う。現行公式仕様には選択IDの読み戻しがなく、生成数と選択呼び出しを分けて扱う。模擬テストは midi-copy で lua tests/retake.lua。

- [SV2 通常プラグインの保存仕様](https://sv2.docs.dreamtonics.com/en/inst-plugin)では外部 .svp は DAW プロジェクトを閉じると自動保存され、手動保存コマンドはない。ホスト内保存は DAW 保存に連動する。現行 BitwigReceiver.lua と公開 SV／Project API に .svp の即時保存操作は確認できない。

- SV2 の WAV 出力では Bitwig 側の arrangement_export_audio（master／stems、24-bit、新規パス）と [SV2 のレンダーパネル](https://sv2.docs.dreamtonics.com/en/render)を区別する。BitwigTranscription は BitwigAudioExport.render に単一 sourceTrack を渡す。単一トラック出力は現行の arrangement_export_audio に未公開。SV2 での実音は未検証。

- macOS の Synthesizer V Studio 2 Pro 2.3.1 のアプリ内実行ファイルは Contents/MacOS/synthv-studio のみ。公式レンダー手順と実行ファイルの文字列調査では .svp から WAV に書き出す公開 CLI は確認できない。SV の debug 出力用の端末起動とは区別する。

- SV2 2.1.1 以降の [Note](https://resource.dreamtonics.com/scripting/Note.html) は getAttributes／setAttributes で expValueX/Y と phonemes の strength・position 等に対応。SV.getComputedAttributesForGroup は解析待ちで空配列を返す。旧 tF0Offset 等は v1 専用。Receiver v6 は数値として返る属性を扱い、MCP の note_index と phoneme.N の N は0起点。midi-copy で lua tests/tuning.lua を実行する。実機は docs/manual-test.md の調声手順を参照。

- Receiver v7のcheckrhythm／rhythmはMCPからコピー先の照合行と出力ごとの元番号・時刻・長さ・歌詞を受信する。lua tests/rhythm.luaで分割・復元を確認する。
