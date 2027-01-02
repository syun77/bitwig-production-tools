# X-TOUCH MINI Working Instructions

## Project purpose

- This directory contains the controller script that integrates the BEHRINGER X-TOUCH MINI MIDI controller with Bitwig Studio.
- Evaluate architecture, implementation, testing, documentation, and naming in the context of reliable X-TOUCH MINI control of Bitwig Studio.

## Development policy

- This project is under active development and does not require backward compatibility unless a later user request explicitly says otherwise.
- Prefer the cleanest current design, including breaking changes, over compatibility shims, deprecated paths, transitional adapters, or preservation of obsolete APIs.
- When changing a design or interface, update every affected implementation, caller, test, fixture, configuration, documentation file, and example to the new form in the same task. Remove superseded code instead of leaving parallel legacy behavior.
- Comments and documentation must describe only the current behavior and rationale. Do not leave change-history comments, migration notes, commented-out old code, or annotations such as "previously," "legacy," or "changed from."
- After completing the requested implementation and its verification, always perform a dedicated final refactoring pass. In that pass, remove duplication and dead code, improve names and boundaries, simplify control flow, update comments and documentation, and rerun relevant verification.
- Treat the refactoring pass as part of task completion, not as an optional follow-up. Record it and its verification in the repository-root `PROGRESS.md`.

## Learned repository knowledge

- 楽曲比較のproduction.jsonは通常の試聴用manifest.jsonと区別する。合成音で `production_audition` を実行後、Companionディレクトリで `swiftc -module-cache-path .build/modules Sources/Companion/ProductionPanel.swift Tools/ProductionSmoke.swift -o .build/ProductionSmoke`、続けて `.build/ProductionSmoke /absolute/path/production.json` で区間長、WAVの読込、一覧外のパス拒否をXCTestなしでも検証できる。

- 通常時の下段1＋上段8（87＋45）は TCP 127.0.0.1:61179 に @midi_copy_to_clipboard と改行を送り、長さ付きの ASCII 応答を受け取る。Companion の Tests/controller.cjs に標準版・導入版のパスを渡して確認する。評価中の下段1は反復、ブラウザーでは決定を優先。

- 導入版と標準版の上段8は host.connectToRemoteHost で 127.0.0.1:61178 に接続する。手元の ControllerHost / Host の公開 API に OS プロセス起動メソッドはない。

- The existing Bitwig controller script is stored under the `x-touch-mini/script/` directory.
- The current script entry file is `script/XToutchMini.control.js`. Use the exact existing filename unless a task intentionally renames it and updates every affected reference.
- The script targets Bitwig Controller API 21, defines one MIDI input and one MIDI output, and supports the X-TOUCH MINI only in MC mode.
- Install the script below Bitwig Studio's user `Controller Scripts` directory, then register `Behringer` / `X-Touch mini` and assign the X-TOUCH MINI ports in Bitwig's Controllers settings.
- Bitwig shortcut actions that lack dedicated API methods can be invoked through `application.getAction(actionId).invoke()`. Enumerate the version-specific callable IDs with `application.getActions()`; localization files are useful for searching display names but are not the authoritative runtime list. The play-start grid-step action IDs are `move_playback_start_time_one_step_backward` and `move_playback_start_time_one_step_forward`.
- ALT + encoder 7 observes `transport.playStartPosition()` and passes that beat position to the API 21 `arranger.getHorizontalScrollbarModel().zoomAtPosition()` method for deterministic anchored zoom. Do not assume localization keys such as `zoom_in_around_playback_start_time` are callable application-action IDs: `Application.getAction()` can return `null`.
- ALT + encoder 6 changes project tempo by 1 BPM per encoder tick through `transport.tempo().incRaw()`.
- ALT + encoder 6 press inserts the NeuralNote VST3 device at the end of the selected device chain using ID `ABCDEF019182FAEB447241754E524E54`.
- ALT + encoder 5 press inserts the Scaler 3 VST3 device at the end of the selected device chain using ID `ABCDEF019182FAEB53634D7353636C33`.
- ALT + encoder 3 press inserts the Zenology VST3 device at the end of the selected device chain using ID `324755DF8FDF4788B4CE5B70A8037EC4`.
- Modifier handling is intentionally sparse: SHIFT takes precedence over ALT; specialized encoder rotations are SHIFT + encoder 8 and ALT + encoders 6/7/8, while other modified rotations fall through to Remote Controls. Most modified button combinations have no distinct assignment.
- The Solo observer must clear `pendingShowSolo` after showing a controller-initiated notification. Clearing `pendingShowMute` instead leaves Solo notifications permanently armed and can suppress a pending Mute notification.
- The selected-track Mute state is stored in the declared `isMute` variable; both its observer and LED update must use that name so the script does not rely on an implicit global.
- SHIFT + LAYER A/B selects the previous/next device. Popup-browser candidate navigation has priority while the browser is open; unmodified LAYER A/B continues to select the previous/next track.
- `CursorDevice.selectPrevious()` / `selectNext()` traverse siblings in the current device chain only; they do not flatten nested slots or layers. Hierarchy changes require `selectParent()` or an explicit entry method such as `selectFirstInSlot(slotName)`.
- Bitwig's bundled Maschine JAM script treats device navigation as two axes: previous/next sibling, plus explicit parent/first-slot entry. It observes slot names and enters `currentSlotList[0]`; this avoids pretending that the API supplies a built-in flattened tree traversal.
- ALT + LAYER A selects the parent device; ALT + LAYER B selects the first device in the current device's first reported slot. SHIFT still takes precedence over ALT, and popup-browser navigation takes priority over both.
- Upper-row MC mode notes 40 and 41 invoke `Application.undo()` and `Application.redo()`, respectively.
- Controller API 21 exposes playback-follow state only on `Arranger`; `DetailEditor` / `TimelineEditor` have no equivalent follow property or action. Bitwig 6.0.11 runtime testing also found no callable Detail Editor follow command through `application.getAction()` or `application.getActions()`, including action ID, name, and menu-text searches. Do not implement SHIFT + follow unless a future Bitwig version exposes a supported action.
- Bitwig 6.0.11 runtime logs show `createArrangerCursorClip()` exists and reports note content (129 note-start steps in the tested bar-1 clip), but `NoteStep.isIsSelected()` returns false for every step through both observer caching and direct `getStep()` scanning. `Application.getActions()` exposes no relative selected-note velocity or pan action (only unrelated actions such as velocity distribution and toggling the pan-expression editor). Arranger selected-note pan/velocity editing is therefore unavailable through the public API in this version.

- Bitwig 6.2 Beta 1 release notes list Controller API 26 additions for including project/track Remote Controls in device navigation via `DeviceBank.setShouldIncludeTrackControlsDevices()` and `PinnableCursorDevice.setCanPointAtTrackControlsDevice()`. Existing API 21 navigation does not opt into these. API 26 also changes note-step assignment to the grid step nearest the note start. See https://downloads.bitwig.com/6.2%20Beta%201/Release-Notes-6.2-Beta-1.html.
- The bundled 6.0.11 Controller API docs mark `Track.returnToArrangement()` and `Transport.returnToArrangement()` as API 1. A controller can already return the selected track or all tracks, respectively. The 6.2 Beta 1 additions supply Launcher-active and queued-return state and explicit return actions. Track Remote Controls also already have `Track.createCursorRemoteControlsPage()`; the 6.2 navigation additions let a device cursor reach track and project remotes.
- Bitwig の同梱 API 文書では RemoteConnection.setReceiveCallback の受信に 4 バイトのビッグエンディアンの長さを前置し、コールバックには本文だけが渡る。JavaScript の send 用バイト列は符号付き。Companion の上段8（note 45）はブラウザー決定を優先し、通常時はローカル接続を開始する。実機での接続確認は別途必要。

- 評価モードでは上段1〜4（89、90、40、41）が INSERT・見送り・保留・採用。下段6・7（93、94）は routeReview を通過し Bitwig 側で処理。標準版と導入版の Tests/controller.cjs で確認。返信はリング8値、INSERT LED の点灯値、採否、A固定、反復、非表示の13値。下段1・3（87・91）が反復・見送り非表示で、下段4（92）は送信しない。非表示は一覧読込時にオン。Tests/loopback.py は未接続の起動直後に実行し、返信の末尾2値の切替も確認する。上段6・7（43、44）は Companion がサンプル時のみ再生・停止として処理。上段1の点滅は Companion の返信9番目で1秒ごとに切り替える。Tests/loopback.py の音量はノブ5（添字4）。

- 評価ノブは Panel.swift の Rating 拡張で明度を決める。「理想的」の明度と0.5秒の発光は Review.swift の Rating.isIdeal を共有する。PanelTests.testRatingDialBrightness で段階を検証できる。

## モードの区別

- X-TOUCH MINI RX MIDI DATA の Operation Mode Select は GLOBAL CH の CC 127、値0が Standard、1が MC。現行スクリプトは MC 専用。通常／評価は本体モードを保って startReview と finishReview で切り替える。Companion の評価表示設定とは独立。

- 通常時の SHIFT＋上段8 は Companion の 61178 へ @4 を定期送信して MIDI 比較を開始する。評価は @1。比較中のノブ押下は32〜34、上段1〜3は89・90・40。標準版とノート編集機能のある導入版の Tests/controller.cjs が通過。個人版を更新するときはリポジトリ版で全置換せず差分を照合する。

- 比較中は @5,再生フラグ,拍×960 の整数値で現在位置を通知し、@4 の周期でも再送する。上段4/6/7 は MIDI 41/43/44。標準・導入版の controller.cjs と Companion の模擬入力で確認。上段6相当から transport_control で実機停止位置が差分拍へ移動し、復帰後の current_beat が元値に一致した。

- MIDI 比較中のノブ5押下（MIDI 36）は既存の転送で同時音 → 1拍 → オフの切替に対応。Tests/controller.cjs で転送を確認できる。

- MIDI 比較中の上段1（89）はクリップ選択固定の切替。標準版と導入版で @3,89 の転送を確認。トラックモードは固定しない。

- Companion 返信の9番目は上段1の LED。比較時は選択固定、評価時は INSERT を示す。比較で @3,89 後に @4 を送っても点灯状態を保持する。

- ALT＋上段8 は @6 でキュー一覧を通知。API 21 の transport.setPosition と arranger.getHorizontalScrollbarModel().zoomToContentRegion を共用し、クリック返信 N,世代,番号 は現在のマーカー一覧と照合する。送信時は日本語を JSON の Unicode エスケープで ASCII 化する。

- ナビゲーションのBPMは千分の1単位で通信する。B,目標値 を受信した時点で tempo().getRaw() を保存し、setRaw 後に読み戻して一致したら @6 の previousTempo で入れ替え前の値を返す。0は確認失敗、省略は通常の更新。

- ナビはノブ1押下（32）または T で表示切替。@6 の timeline が true の間は @5 の位置（960単位）を共用し、P,整数拍 で移動する。4/4換算で67小節2拍目は P,265。

- Companionのタイムラインでは通常ホイールで4〜256拍、Shiftで表示だけを移動、Optionで整数拍のP要求と追従。模擬接続で32→16→32拍と拡大後のクリックを確認。

- ナビの初期表示はコントローラーのstartReviewでtimelineをnavigationと同じ値にする。Tests/controller.cjsで初回@6と@5、ノブ1押下の一覧切替を確認。

- ピアノロールの試聴と単音編集は同じ edit_revision を照合する。ドラッグの最終音と編集を並行送信すると、移動成功後に試聴が旧版として拒否される。最後のノートオン応答を待ってから確定し、版を使わないノートオフは独立して送る。実機評価では試聴API往復時間と実際のオーディオ出力遅延を区別する。

- ピアノロールは1ドラッグごとに確定し、再取得後の選択は音高・チャンネル・丸めた開始位置で照合。VELで一部だけ変更した場合は選択全体の位置を保持する。Undo／Redo はプロジェクト全体に作用し、実機で一括削除8音の復元を確認した。

- 比較モードの回転は @2,ノブ番号（0始まり）,差分。1〜3は比較、4〜8はピアノロール表示中だけ入力設定を変更する。ゴーストは比較Bまたは単体行の固定コピーで、トラックモードを除外する。比較パネルを閉じるときはピアノロールまで閉じる全体のhideを使わない。

- ピアノロールの再生位置は比較モードの @5 を優先し、通知が1.2秒途絶えたら project_snapshot を使う。再生線の位置はアレンジャーのクリップ長で範囲判定した後、ループ周期に折り返す。追従の描画試験は先頭から表示範囲外へ直接移動する。既に表示中の位置ではスクロールしない。

- ピアノロールの分割は同じ元番号を使うupdateとcopyをbatchに入れる。貼り付けには元クリップの番号を持ち込まず、取得したrelease_velocityとmutedも含めてaddする。AppKitテストはキーウィンドウの限定を考慮し、非表示テストでのみisKeyWindowを模擬する。

- ピアノロールの加工は元の選択を使って再計算し、RollPreviewを描画にだけ使う。確定時は保存したrevisionをcommitに渡す。等分割は元音を更新し、残りを同じ元番号からcopyする。AppKitで2音の3等分が1回のbatchで6件になることを確認。

- ヒューマナイズの各軸は値が0でも1音につき3サンプルを消費する。同じseedのまま強弱の幅を変えても位置と長さが変わらないことを合成データで検証。ストラムは同じ開始位置の異なる音高を対象にする。

- 和音スタンプでは固定形のルートだけを音階補正し、ダイアトニックは7音スケールから1つおきに取る。ブラシは通過した中間列でも個別に補正する。CompareChordsによるコード名はミュート・ゴーストを除外し、入力済みの版とモードごとに計算する。

- タイムバーの区間はクリップ内の0起点の拍で保持し、transport_controlにはアレンジャー上の開始拍を足す。実機で区間再生、折返し、停止後のloop_active・loop_start_beat・loop_duration_beats復元を確認。再生位置は別のseekで復元する。外部でループ設定が変わった場合は停止も復元もしない。

- ピアノロールの編集先は選択中の edit_target で再取得後も維持できる。ノート表現の event_index は表示順でなく note_index を使う。音声背景は AVAudioFile を8192フレームずつ読み、各列に全チャンネルの最小・最大値を保持する。

- アルペジオの初出は元の note_index を更新し、2回目から copyFrom に同じ番号を指定する。展開した音を音高順に並べてから方向を適用すると、1オクターブを超える和音でも上昇順を維持できる。

- スイングは同じ時間変換をノートの開始と終了に適用すると連続同音の境界を維持できる。アルペジエーターでは最後の不完全なペアを均等のままにすると、後半開始が範囲外に押し出されない。

- ピアノロールの⇧⌘ドラッグは操作開始時の選択と現在のヒット集合の対称差を毎回計算し、離した時だけ確定する。矩形に再入場しても選択が二重反転せず、取消時は元の選択を維持する。

- ピアノロール数値欄は表示用の丸めた値と入力値を分離し、空欄には変更を送らない。既存MCPのノート更新で channel は0〜15、release_velocity は0〜1。UIは1〜16と0〜127を用い、チャンネル変更後の同音衝突を確認する。

- ノート結合の可否はチャンネルと音高の組ごとに未選択音を含めて開始順に走査する。未選択音やミュート状態の変化でグループを区切り、削除対象は選択中の元note_indexから結合後に残る番号を除いて求める。

- VEL直線入力は押下時の選択を保持し、ドラッグごとに押下点からの差分を再作成すると、引き返した部分の変更を除外できる。強弱カーブの時間軸は先頭・末尾の開始位置を使い、同時発音を同じ進行率で処理する。

- フレーズ反復は RollChanges.copying を有効にして各複製の index に取得元の note_index を保持する。元音は衝突判定とコード解析に含め、選択復元には複製の位置だけを使う。

- ピアノロールのステップ入力は開始位置からの累積tick（960/拍）で進め、各操作のtick数を保存する。途中でスナップを変えても戻すと元の位置に復帰し、末尾判定から戻しを除外するとクリップ終端でも取消可能。
