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
