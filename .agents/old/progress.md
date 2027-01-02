# 完了済みの作業進捗

## Bitwig Production Tools

### Bitwig MCP 0.26.0 90年代Trance制作改善 Phase 1〜7（2027-01-02）
- 拡張のBitwigTrackAutomation、BitwigDrumPads、DrumMachineTool、BitwigNestedDevices、BitwigSamplerSlices、NativeDeviceParametersとSampleDestinationTest、gradle.propertiesを更新。CLI、tools/studio の8モジュール、test_studio.py、STUDIO_TOOLS.md、READMEを追加・更新。標準シンセとバンク、レーン、役割別展開、ミックス、マスター、チェックポイントと納品、stdioが対象。
- X-TOUCH MINI Companion のApp.swift、ProductionPanel.swift、Tools/ProductionSmoke.swift、READMEを更新。最終整理で音声準備・切替を分離、旧プレーヤーの停止、長さ照合、CLIの既存ツール優先と復元時の競合検査を実施。
- JDK 21、./gradlew --offline --settings-file local.settings.gradle.kts test bwextension で286件成功。python3 -B -m unittest discover -s tools は51件成功。/usr/bin/python3 -B -m unittest test_studio はtoolsで29件成功。Ruff --target-version py39 --ignore FA100、git diff --check 成功。Swiftは ./swift-local test でXCTestなし。単独試験、build.shリリースとcodesign --verify --strict は成功。
- 0.25.0稼働中にstdioで302件、4機種初期化のdry-run、MIDI展開とレーン複製の計画、108クリップ・11,182音の読み取り、版一覧・依存検証、納品プレビューを確認。合成WAVで単音検査・2モードA/B・ステム一覧の検証成功。曲を変更していない。
- 旧拡張とリポジトリ内のCompanion配布版を ~/.bitwig-mcp/extension-backups/before-0260.G8oIHG に退避後に配置。cmp一致、doctorは稼働版0.25.0と配置0.26.0の差のため終了値1。再起動・新機能の実機書き込みはPROGRESS.mdに残した。既存のプリセット作業差分を保持。

### Polysynth MCP と XNB 3音色（2027-01-02）
- Polymer 完了後、PhasePatch、Fm4Patch、Polymer、UtilityDeviceTool、McpServerManager、CLI、README、PolysynthPatchToolTest、polysynth_trio.py、test_polysynth_trio.py と知見を更新。初回退避 before-polysynth.4L4qfO。並行ビルド中の一時的なクラス欠落を再試験で解消。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。tools で python3 -B -m unittest test_polysynth_trio test_fm4_voices test_polymer_bass 9件成功。doctor は missing 空、running_features_match true、配置 cmp 成功。
- 新規 Polysynth Trio で自作MIDI 4/8/8音、Dry/FX 各3種を保存、レンダー、再読込して32/39/37、49/54/52項目と変調を照合。FXは標準機器で近似。Music にプロジェクト、プリセット、試聴、検査済みZIPを保存。完了。

### Polymer ベース音色の操作拡張（2027-01-02）
- Polymer、BitwigFm4Modulation、NativeDeviceParameters、BitwigNestedChains、BitwigArrangementReader、ArrangementController、McpServerManager、UtilityDeviceTool、PolymerTest、PolymerToolTest、polymer_bass.py、test_polymer_bass.py、README と知見を更新。polymer_patch でモジュール交換、波形、変調、Poly Grid 変換。空の帯域スロットも列挙。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は260件成功、tools で python3 -B -m unittest test_polymer_bass は3件成功。git diff --check、配置 cmp、一覧登録成功。開始前の拡張は ~/.bitwig-mcp/extension-backups/before-polymer.6VzI81 に退避。
- New 1 の先頭で2モジュール交換・波形読込・正負変調・解除・循環と異種交換の拒否・Poly Grid 化後の Undo を確認。新規 Inst 3 で --fx --wavetable により95項目、Macro 65%、追加3経路と3帯域4デバイスを確認。検証用2トラックを残し後者を選択。未保存、再生なし。作者固有の波形と設定値の一致は検証対象外。変換後の自由配線は対象外。

### Polymer MCP 対応（2027-01-02）
- Polymer、NativeDeviceParameters、BitwigNativeParameter、BitwigArrangementReader、ArrangementController、UtilityDeviceTool、McpServerManager に polymer_insert と polymer_parameters を追加。PolymerToolTest、README、.agents/bitwig-mcp.md にテスト・手順・知見を追加。
- 通常設定の Nyx は入れ子の Git 判定で失敗。JDK 21 の ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は logger モック修正後に255件成功、失敗・スキップ0。git diff --check 成功。旧版を ~/.bitwig-mcp/extension-backups/before-polymer.aNHqPL に退避、導入版は cmp 一致。起動中の list で2件確認。
- New 1 の選択中の空トラックで専用挿入、38項目取得、3項目の変更と Undo 後の全件一致を確認。検証用 Polymer 自体の取り消しは他の編集を戻すリスクで自動承認レビューが拒否したため残置。保存なし。

### Bitwig MCP 0.25.0 シンセ操作と制作機能の改善（2027-01-01）
- Phase 2 は SynthProfile、MixSession、MixTool、SynthSound、LiveSynthBank、SynthBank で4音源の役割別初期化、単音測定、現行バンク保存・復元を実装。SynthWorkflowTest を含め247件成功。
- TrackSetup、BitwigApiFacade、SectionComposer、AutomationBatch、BitwigTrackAutomation、MixerActions、NativeDeviceParameters、SectionComparison、section-monitor.html でテンプレート、一括作成、変奏、小節指定、パッド、EQ、サイドチェイン、リファレンス比較、ローカル試聴に対応。Production、FinishingTool、CompositionTool、CLI、gradle.properties、README、PRODUCTION_ACTIONS.md、ProductionActionsTest、ProductionEditsTest、FinishingTest も更新。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。252件、失敗・スキップ0。node --check と git diff --check 成功。0.23.1 は ~/.bitwig-mcp/extension-backups/before-0250.hNtHm2 に退避、0.25.0 配置後に cmp 一致。doctor は稼働0.22.1で22件不足のため終了値1。未保存タブ保護のため再起動せず、実機確認を PROGRESS.md に残した。

### Bitwig MCP 0.23.1 Phase 1 安定性（2027-01-01）
- 実装・配置完了。DeviceReadiness、ArrangementController、UtilityDeviceTool、McpServerManager、BitwigApiFacade で device_insert の任意待機と mixer_inspect、MixModel、MixSession、BitwigTrackAutomation、MixTool でレーン照合・失敗箇所表示と部分結果に対応。CLIのタイムアウト、README、gradle.properties、ProductionDeviceTest、StabilityTest を更新。
- JDK 21 の ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。240件成功、スキップ0。旧0.23.0を ~/.bitwig-mcp/extension-backups/before-0231.NxuoZO に退避。配置版と成果物は cmp 一致。doctor は稼働版0.22.1のため終了値1。未保存タブを保護し再起動後の実機検証は PROGRESS.md に残す。

### Bitwig MCP 0.21.0 制作工程の5機能（2027-01-01）
- 実装・導入完了。ArrangementExpand、ParameterUnits、StudioWorkflow、MasterFinalize、既存のパラメーター操作・ルーティング・CLI・版番号を変更。使い方は bitwig-mcp/tools/STUDIO_WORKFLOW.md と README。旧拡張は ~/.bitwig-mcp/extension-backups/before-021-gc8hb487 に退避。
- JDK 21 で ./gradlew --settings-file local.settings.gradle.kts test bwextension 成功。FinishingTest、StudioWorkflowTest を含む224件成功、スキップ0。合成 WAV とモックで確認。ビルド成果物と導入ファイルは cmp 一致、git diff --check 成功。実機の再読込と動作確認は下記のとおり完了。

- 再起動後 project_snapshot と tools/list で 0.21.0 と4ツール・単位指定を確認。専用の New 2 に合成 WAV と MIDI を配置。arrangement_expand で8→192小節、MIDI20・音声24・キュー3、移動・重複拒否と project_undo 1回で復元。別途 alias も成功。ms/s、比率、%、kHz、dB、パン、異種単位拒否とマスターの dry_run を確認。
- music_preview はMCP添付と保存WAVが一致、6 MiB超の添付省略と個別出力、A/Bともに−21.5 LUFS。mix_analyze_sections はキュー自動分割、無音警告、明示範囲の差−1.15 LUと再生位置復帰を確認。master_finalize は実機3回で−14.29 LUFS、−6.15 dBTP、FFmpeg ebur128 でも確認。未達・キャンセル時のリミッター復元と出力抑止、既存ファイル拒否、WAVからの−14.02 LUFS出力を確認。既存曲は未編集。並行作業のため未保存タブは閉じず停止。残作業なし。

### 制作工程からの MCP 改善案（2027-01-01）
- 完了。ループ制作から全曲のミックス・マスタリングまでの再試行を既存機能と照合し、表示単位の明示、MIDI 衝突箇所の特定、区間別解析、マスター全編の再測定、編集可能なセクション配置を提案。
- git status --short と rg、sed で README、NativeDeviceParameters.java、MidiBatch.java、MasterAudio.java を確認。調査のみ。進捗記録以外の変更・実機操作なし。残作業・障害なし。実装時は Dynamics の Release と複数クリップの重複エラーから再現する。

### 2027-01-01 MORPH 0.3.0 導入・Brostep 3音色
- vst/morph/presets の3 XML と build.sh、README.md、BROSTEP.md を更新。ユーザー保存先が書き込み不可のため署名前に同梱。旧版を退避して導入し codesign --verify --strict と diff -qr 成功。
- vst/morph/build.sh、vst/common/test-clap.sh morph、JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension、git diff --check 成功。Bitwig 実機で0.3.0を確認、plugin_set_checkedで新4値を変更・復元して全106値一致。
- 3トラックでMIDI 29、velocity 100を140 BPMでtrack_render。ピークは順に−4.03、−4.83、−5.50 dBFS（モノ変換）。Hard Wobble は110/140 BPMで8分刻みの高域変化が一致。Bitwig保存の3プリセットと比較プロジェクトで波形と変調経路4/3/3件を確認。旧タブ維持のため再起動せず。残るUIと専用MCPの確認はPROGRESS.md。

### 2027-01-01 MORPH 0.3.0 Vowel Filter・Step Glide
- vst/morph の Brostep.h、BrostepPanels.h、processor.py、CMakeLists.txt、controls.txt、tests/brostep.cpp と BROSTEP.md、README類、BitwigMorph / BitwigMorphTest / SynthTool を更新。PLUCK後に4値を追加。
- vst/morph/build.sh、vst/common/test-clap.sh morph 成功。clang++ -std=c++20 -O2 vst/morph/tests/brostep.cpp で44.1/48/96 kHzの45ピーク、左右・復帰、2/8/32点補間を検証。一時CLAPホストで旧102項目のID・順序・既定・範囲一致、新4値保存復元と旧状態読込、決定的単音でバイパス時と旧版・Sub迂回の左ch一致、mono/poly変調差と再現性を確認。
- 一時コピーでHEADにMORPHのJava差分とcontrolsを適用し JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test --tests '*BitwigMorphTest' bwextension 成功（6件）。並行作業のProduction.javaが未完のため全体再検証はPROGRESS.mdへ。導入・実機試聴は今回の範囲外。

### 2027-01-01 MORPH Brostep 拡張計画
- 固定版841805a・PLUCK差分を照合し、vst/morph/BROSTEP.md と README.md に母音処理・Step LFO補間の実装順と合格条件を記載。PythonでGrowl波形18件、XML 2件の変調先と歪み、相対リンクを確認。git diff --check で文書の空白エラーなし。
- 調査・計画完了。障害なし。実装・試聴は範囲外。実装時はPLUCK統合後の比較音とID記録から開始。

### 2027-01-01 DENS8 Compact・v0.7 再起動後の音源とEXPERTの確認
- New 1から新規のNew 2に移り、空の先頭トラックを照合しdevice_insert。MCP list --schemaでDENS8の8ツールとplugin_status・plugin_set_checkedを確認。専用SwiftツールのcaptureでEXPERT 862×456。check_bitwig_inspect.py 13項目一致。Dens8Edge 0→100%でMIDI48、velocity80、550ms、ピーク69/67、両方note_off_sent、変更はEDGEのみで復元成功。37.5%の読み返し、使い回し拒否、50%での競合拒否と復元も成功。
- check_synth.py dens8 "New 2" 0 --round-trip --audition は4ノブ往復、ピーク72/69、110項目誤差0。導入先diff -qr一致、obxf-tests '[compact],[edge]' 4件1182 assertions成功。実機LABとMCP非公開項目はPROGRESS.mdに継続。ソース・設定変更なし。


### 2027-01-01 DENS8 コンパクト表示 実装・配置完了
- Dens8LabLayout / AnalogLab / Dens8MacroPanel / ObxfEditor / Utils と tests/state.cpp、DENS8 README、操作ガイド、設計案を更新。保存済み既定倍率を優先し未指定時75%。Compact は EDGE を含む13項目、4レベル、8行を維持する。
- cmake --build ignore/dens8 --parallel 6 --target OB-Xf_VST3 obxf-tests 成功。obxf-tests [compact] 281 assertions、全158件成功。75/85/100%の画像で配置、候補名、マクロ操作を確認。check_dens8.py は621音色、145公開項目、44.1/48 kHz成功。codesign --verify --strict と配置先 diff -qr、git diff --check 成功。
- 旧版 ~/.bitwig-mcp/before-dens8-compact.C5zhoB に退避。実機確認は PROGRESS.md を参照。

### 2027-01-01 DENS8 v0.7 EDGE 実装・配置完了
- GroupRows / Motherboard / Voice / OscillatorBlock で各声の飽和と乱数条件を管理。Dens8Macros、ParameterCoordinator、ObxfProcessor、AnalogLab、LabRender、tests/state、検証スクリプト、ガイド、BitwigDens8 / Dens8Bridge / SynthTool / Dens8EditsTest 更新。マクロ版2にEDGEを保存し版1を移行。
- cmake --build ignore/dens8 --parallel 6 --target obxf-tests OB-Xf_VST3、obxf-tests 157件、[engine-golden] 旧111件完全一致。急変時の期待値を直前の実効値から20 msの線形補間へ修正。check_dens8.py 621音色・145項目、check_edge.py 32音・6条件、[edge] 3音色のRMS差最大0.0722 dB。Gradle test bwextension 171件、test_check_synth 7件成功。LAB画像、codesign --verify --strict、diff -qr、cmp、git diff --check 確認。
- 退避先 ~/.bitwig-mcp/before-dens8-07.oUbdxI。起動中のMCPは旧版。再起動後の実機確認を PROGRESS.md に継続。

### 2027-01-01 DENS8 v0.6.2・v0.6.3 実装・配置完了
- Dens8Macros、AnalogLab、ObxfEditor に選択・表示状態・経路出力を追加。PluginGuard 診断、Dens8Bridge、BitwigDens8、MCP登録、汎用書き込み制限、check_synth.py、テストとガイドを更新。PHAZ6 と SynthEdits の表示確認処理を共有。保存形式と旧ノブ順を維持。
- cmake --build ignore/dens8 --target obxf-tests OB-Xf_VST3、obxf-tests 154件、check_dens8.py 621音色・44.1/48 kHz、Gradle test bwextension 170件、python3 -m unittest test_check_synth 7件成功。旧108件固定テストを総数と既存ノブ位置検証に改訂。codesign --verify --strict、配置先のdiff -qrとcmp、git diff --check 成功。
- 退避先 ~/.bitwig-mcp/before-dens8-063.RXeuZC。起動中の拡張は旧版。Bitwig再起動後の照合は PROGRESS.md に継続。

### 2027-01-01 PHAZ6 v0.9.14 PLUCK実機比較完了
- New 1先頭にPHAZ6を追加。SnapBass>4 65、FmRhodes18 74、PIANO 3 80、Glockensp 86で個別OFF→ONのピーク58/57、51/53、51/47、54/53。SynLead.39とL.A.Pad 4Bは42から0を確認。各完了ペアの基準へ303値一致。
- 初回ピアノでNew 2へ切替、ノート停止確認失敗、戻った後restore timeout。起動音色Say Again.と初期FXを手動復旧し後半再試験成功。中断前後の303値直接比較は未実施。New 2のDENS8選択・エンジン有効に戻した。保存なし。

### 2027-01-01 PHAZ6 v0.9.14 プリセット別PLUCK設定、配置完了
- vst/phaz6 CMakeLists、README、scripts/design_factory_fx.py、source/FactoryEffects.h・inc、PluginData.cpp、parameter/ParametersMapper.cpp、tests/browser_test.cpp・check_factory_fx.py。低高2音の時間特性と音色種別から減衰を設計し、初回に3dB超低下した12件を調整。従来のFX13値は全件不変。
- ./build.sh、./test-browser.sh、旧版と新版のPHAZ6_RENDER、check_factory_fx.py成功。全1056枠の選択・音声、手動値復元、543枠のPLUCK有効（旧版比RMS中央値−0.71dB、最大低下2.80dB）、513枠のOFFは旧版とサンプル一致。compare.py 192条件一致。旧版はvst/phaz6/build-backups/pre-0914.BuQqaw。ユーザーVST3配置後diff、署名、check_pluck.py成功。依頼範囲完了。Bitwig再起動後にFmRhodes18=74などを再選択して確認可能。

### 2027-01-01 PHAZ6 0.9.13 PLUCK実機比較完了
- New 1の空の先頭トラックにPHAZ6を配置。FmRhodes18をMIDI 64、強さ78、1900msで比較。PLUCK 0/20/35/50/75/100/20（個別バイパス）でピーク53/45/49/51/54/52/51。全7回の設定値とNote Offを確認し、復元verified、全303値最大差0。保存なし、配置維持。残作業なし。

### 2027-01-01 PHAZ6 v0.9.13 配置完了
- v0.9.12はvst/phaz6/build-backups/pre-0913.AG5Z9hに退避。ユーザーVST3のPHAZ6.vst3をv0.9.13に更新。diff -qr、codesign --verify --strict、配置先に対する tests/check_pluck.py（44.1/48/96kHz、再発音、全体・個別バイパス、マクロ）合格。ソース変更なし。導入の残作業なし。Bitwig再起動後、FX右下のPLUCKで試聴可能。

### 2027-01-01 PHAZ6 v0.9.13 Pluck実装・検証完了
- vst/phaz6 CMakeLists、README、docs/macros、source/Pluck.h・PluginProcessor.h/cpp・PluginData.cpp・Macros.h・Phaz6Effects.h・ui/EffectsPanel.h、tests/browser_test.cpp・check_pluck.py・check_macros.py・compare.py・check_bypass.py。各ボイスに2段の減衰LPFを追加。0は原音。個別・全体バイパスと4マクロ対応。
- ./build.sh、./test-browser.sh、check_pluck、check_macros、compare、check_bypass合格。44.1/48/96kHz、全1056音色、52経路、旧版192条件一致。署名・ZIP検査成功。build/Pluck-AB.wav（0/35/75）とbuild/PHAZ6-0.9.13-macOS.zip作成。依頼範囲の残作業なし。配置先は0.9.12のまま。

### 2027-01-01 PHAZ6 v0.9.12 個別FXバイパス実装・配置完了
- vst/phaz6 の CMakeLists.txt、README.md、source/Phaz6Effects.h、source/ui/EffectsPanel.h、tests/browser_test.cpp、tests/check_bypass.py、tests/compare.py。8段の見出しから操作。EQは3バンド一括。全体スイッチと独立して保存。旧版では個別バイパス解除。
- ./build.sh、./test-browser.sh、check_bypass.py、check_macros.py、compare.py合格。各段のみ中立化した音声と全段オフの原音一致、旧版192条件一致、全1056枠とUIを確認。v0.9.11をvst/phaz6/build-backups/pre-0912.517kZMに退避。ユーザーVST3でdiff、署名、8値復元合格。依頼範囲残作業なし。Bitwig再起動後は PHAZ6 Bypass Drive 等の8項目で実機試験可能。

### 2027-01-01 PHAZ6 v0.9.11 実機比較完了
- New 1の空の先頭トラックにPHAZ6を配置。Bitwig MCPで6音色をFX OFF→ON試聴。PIANO 3、FmRhodes18、SnapBass>4、Glockensp、SynLead.39、L.A.Pad 4Bのピーク47/48、55/53、56/57、56/53、68/65、55/55。全12回Note Off、切替時に他288値不変、全6回restore verified・全289値誤差0。保存なし、配置維持。残作業なし。

### 2026-12-31 PHAZ6 v0.9.11 FX全体のバイパス実装・導入完了
- vst/phaz6 の CMakeLists.txt、README.md、source/Phaz6Effects.h、source/ui/PresetBrowser.h、tests/browser_test.cpp、tests/check_bypass.py、tests/check_macros.py、tests/compare.py。末尾に PHAZ6 FX Bypass を追加。FM LAB、EXPERT、ブラウザーで状態共有、SYX選択時も保持。旧版状態はFX有効。
- ./build.sh、./test-browser.sh、check_bypass、check_macros、compare.py 合格。原音一致、残響消去、解除後のマクロ復元、1056件選択、旧版192条件一致。v0.9.10はvst/phaz6/build-backups/pre-0911.BVC6zfへ退避。ユーザーVST3配置先でdiff、署名、check_bypass合格。依頼範囲の残作業なし。Bitwig実機では再起動後に同梱音色を選んでFX ON/OFFを切り替える。

### 2026-12-31 PHAZ6 0.9.10 実機試聴完了
- New 1の空のInst 1へPHAZ6を配置。Bitwig MCPでPIANO 3、FmRhodes18、SnapBass>4、Glockensp、SynLead.39、L.A.Pad 4BのFX13値がFactoryEffects.incと一致。phaz6_auditionのピーク47/54/57/52/65/52、全回Note Offとpreset_restore verified、全288値最大差0。配置維持、保存なし。残作業なし。

### 2026-12-31 PHAZ6 v0.9.10 同梱全1,056枠のFX設定・配置完了
- vst/phaz6 の CMakeLists、README、scripts/design_factory_fx.py、source/FactoryEffects.h・inc、Phaz6Effects.h、PluginData.cpp、PluginProcessor.cpp、parameter/ParametersMapper.cpp、tests/browser_test.cpp・render_factory.h・check_factory_fx.py。MIDI 48/72の音響特徴と名前で1051種類を調整し、Keys 85音色の既存4値を維持。12ノブとTypeを選択・取消・復元。
- ./build.sh、./test-browser.sh、PHAZ6_RENDER=dry/wet、check_factory_fx.py合格。ピーク−4.88 dBFS。AT&T- RINGの72のみ原音・処理後とも無音、48発音。check_effects、check_harmonizer、check_macros、compare.py合格（192件サンプル一致）。旧版カスタムFXとマクロの比較はEQを整数dBの正規化値に合わせ、全290値とステレオ出力一致。
- v0.9.9は vst/phaz6/build-backups/pre-0910.NmCTIi に保存。ユーザーVST3配置後diff・codesign・旧版状態・check_macros合格。git diff --check -- vst/phaz6 正常。比較用一時音声を削除。依頼範囲の残作業なし。Bitwig上で試す場合は保存・再起動後にプリセットを再選択。

### 2026-12-31 PHAZ6 v0.9.9 Harmonizer実機試聴完了
- 初回接続拒否後、未起動のBitwigを起動。New 1 の空の先頭トラックにPHAZ6を挿入。plugin_parameters で5モードと12深さを確認。FmRhodes18を選び、Shimmer、Width 55、Strength 65、Amount 0/20/50/0 を読み戻し、phaz6_audition でノート64、強さ78、1450 ms。4回のピーク54/55/55/52とノートオフを確認。聴感評価はしていない。
- FXを戻し phaz6_preset_restore verified、全288項目最大差0。PHAZ6は配置したまま。保存なし。コード変更・残作業なし。

### 2026-12-31 PHAZ6 v0.9.9 Harmonizer実装・配置完了
- Harmonizer.h、msfa/dx7note、PluginProcessor、Macros.h、Phaz6Effects.h、EffectsPanel.h、PresetBrowser.h、CMakeLists、README、docs/macros.md、browser_test.cpp、check_harmonizer.py、check_macros.py、compare.py を更新。各ノートに最大4部分音を付加。5モードと3ノブ、ドラッグ、元音・追加音の周波数表示。旧パラメーター順を維持。
- ./build.sh、./test-browser.sh 230件、check_harmonizer.py の5モード・ベンド・3レート和音・マクロ、check_macros.py の48接続保存が成功。Keys85音色、compare.py 192条件、旧FX全36接続の保存状態で音声完全一致。48 kHz/256、4和音10秒のオフライン処理5回中央値はOFF 36.15 ms、Amount 50% Width 100% 42.57 ms。旧版は vst/phaz6/build-backups/pre-099.KwKmU9 に退避。導入後の署名・差分・Shimmer発音確認成功。Bitwigの再起動・実機試聴は未実施。障害なし。

### 2026-12-31 PHAZ6 v0.9.8 FXマクロ完了
- Macros.h、Phaz6Effects.h、PluginProcessor.cpp、State.cpp、EffectsPanel.h、PresetBrowser.h、MacroPanel.h、PluginEditor.cpp、CMakeLists、README、docs/macros.md、browser_test.cpp、compare.py、check_macros.py を更新。旧40マクロ項目のID・範囲を維持し、9ノブ×4マクロの深さを末尾に追加。FM LAB・EXPERTからドラッグ可能。
- ./build.sh、./test-browser.sh 215件（両画面72通り、取消と復元）、Keys85件のcmp、tests/compare.py 192条件、0.9.7のOP割り当てとEQ・リバーブ状態の音声完全一致。署名と配置差分確認、導入後の tests/check_macros.py で36接続の保存、9ノブの直接設定との音声一致と解除を確認。v0.9.7は vst/phaz6/build-backups/pre-098.V2WgfI に退避。障害なし。実機でのGUI操作はBitwig再起動後に可能。

### 2026-12-31 PHAZ6 v0.9.7 軽量FX追加・導入完了
- ToneEffects.h、Phaz6Effects.h、EffectsPanel.h、CMakeLists、README、browser_test.cpp、compare.py、check_effects.py を更新。3バンドEQ、並列コンプレッサー、4段フェイザーをコーラス前で処理。Keysの旧4値は保持、新5値は共通設定。
- ./build.sh と ./test-browser.sh 190件成功。旧版との keys.f32 の cmp で85音色完全一致、tests/compare.py 192条件一致、tests/check_effects.py 44.1/48/96 kHz 合格。単音10秒48 kHz、256フレームのオフライン7回中央値は全オフ31 ms、新3種45 ms、全7種67 ms。v0.9.6 は vst/phaz6/build-backups/pre-097.QlaoJk に退避。導入後に署名、差分、9パラメーター、tests/check_macros.py を確認。障害なし。Bitwigは再起動せず、実機試聴は再起動後に可能。

### 2026-12-31 PHAZ6 v0.9.6 Keys FX 完了
- KeysEffects.h に同梱Keys 85音色の個別設定を追加。Phaz6Effects、PluginData、PluginProcessor.h、ParametersMapper、State、PresetBrowser、browser_test.cpp、README、CMakeLists を更新。Keys以外では従来のFXを維持。手動編集とKeys選択前の設定を保存・復元。
- ./build.sh、./test-browser.sh 169件（全85件で単音のステレオ出力、971件の維持、取消と工場音色要求の復元）、ZIP照合で85通り、tests/compare.py 187値復元と192条件完全一致。旧版は vst/phaz6/build-backups/pre-096.nzdpcr 。導入後の署名・差分照合成功。障害なし。Bitwig実機の試聴は再起動後に可能。

### 2026-12-31 PHAZ6 v0.9.5 軽量FX 完了
- Phaz6Effects.h、EffectsPanel.h、PluginProcessor、State.cpp、PresetBrowser.h、CMakeLists.txt、README、browser_test.cpp、check_effects.py、compare.py を更新。歪み→コーラス→ディレイ→リバーブ。各1ノブ、ゼロで省略、設定はホスト状態に保存。
- ./build.sh、./test-browser.sh 156件、tests/check_effects.py 44.1/48/96 kHz、tests/compare.py 187値復元・192条件一致、配置後 tests/check_macros.py、署名と差分確認成功。Pedalboard はステレオ、モノはJUCE直接試験。48kHz・256フレーム単音10秒オフライン処理の中央値は全オフ28ms、全50%で45ms（各5回）。旧版は vst/phaz6/build-backups/pre-095.0ONZmA。導入済み、障害なし。Bitwig上の表示と試聴は再起動後に確認可能。

### 2026-12-31 PHAZ6 v0.9.4 表示制御のMCP実機確認完了
- 再起動後の CLI list に両ツールあり。停止中の New 1 の空の先頭トラックに PHAZ6 を配置。tests/check_bitwig_view.py "New 1" 0 が初期状態とマクロ適用中の両方で成功。FM LAB → EXPERT → FM LAB で他の226値が完全一致。
- phaz6_inspect で86項目と4マクロの一致を確認。M1 Glass 50%、OP2 Level 52、深さ+18、実効61。phaz6_revert 後に全227値の最大差0。FM LABで配置を維持、保存なし。目視は対象外。記録のみ変更、残作業なし。

### 2026-12-31 PHAZ6 v0.9.4 表示制御の実装・配置完了
- PluginProcessor、PluginEditor、PresetBrowser、CMakeLists、BitwigPhaz6、Phaz6Session、Phaz6Tool、McpServerManager と各テスト・README・docs/bitwig-mcp.md を更新。表示パラメーターを音色照合から分離。
- ./build.sh、./test-browser.sh 133件、compare.py 187値復元・192条件完全一致、Gradle test bwextension 148件、導入後 check_macros.py、codesign、diff・cmp 合格。旧版2点は vst/phaz6/build-backups/pre-094.0MFIJ9 に退避。起動中の CLI list は旧版。実機試験は再起動後。

### 2026-12-31 PHAZ6 v0.9.3 プリセット5段階評価完了
- vst/phaz6 の CMakeLists.txt、source/ui/PresetBrowser.h、tests/browser_test.cpp、README.md を更新。旧お気に入りは★5。ヘッダーと一覧から評価・解除、最低評価で検索できるようにした。
- ./build.sh、ブラウザー試験131件、tests/compare.py（187値復元・192通りの音声完全一致）、配置後の tests/check_macros.py、diff -qr、codesign --verify --strict 合格。旧版は vst/phaz6/build-backups/pre-093.BXTRLl に退避しユーザーVST3に導入。障害なし。Bitwig上の表示は未確認。作業保存・再起動後にプリセット一覧で確認可能。

### 2026-12-31 PHAZ6 v0.9.2 Bitwig 実機確認完了
- 旧記録の未確認項目を検証。lsof・stat・diff・codesign で稼働中の実体を照合。空トラックに挿入、M4の正負の操作・復元は全226値一致。EXPERTでAssign M1→OP2 Rate2、ユーザー協力でM1→OP2 Levelを確認。M1 43%の画面上の水色64→80(+16)、ピンク79→66(-13)がphaz6_inspectと一致。
- Star → Cancel → 再度開く → Favorites 1/1056 → 行の星で解除 → 再度開いて0件、Favorites.txt 空。途中で調整されたM1と基準値を維持、プロジェクト未保存。変更は進捗と .agents/bitwig-mcp.md のみ。残作業・障害なし。


### 2026-12-31 PHAZ6 v0.9.2 EXPERT マクロ・差分表示・お気に入り完了
- vst/phaz6 の CMakeLists.txt、OperatorEditor、PluginEditor、FmLab、MacroPanel、ExpertMacros、PresetBrowser、tests/browser_test.cpp、README.md、docs/macros.md を更新。全54ノブと FM LAB の相互編集、可動範囲と符号付き変化、EG輪郭、一覧の星と件数フィルターを追加。Favorites.txt 互換を維持。
- ./build.sh、./test-browser.sh 116件、compare.py 旧187値・192音声の一致、check_macros.py、git diff --check 成功。描画画像と保存・再読込を検証。旧版は build-backups/pre-092.muojPH に退避。配置後の diff・署名・check_macros.py 成功。MCP変更なし。依頼範囲の残作業・障害なし。起動中のBitwig上のマウス操作は未確認。


### 2026-12-31 PHAZ6 v0.9.1 ドラッグ割り当て完了
- vst/phaz6 の CMakeLists.txt、source/ui/MacroPanel.h・FmLab.h、tests/browser_test.cpp、README.md、docs/macros.md を更新。常設 M1〜M4 と Assign から Level と EG へドラッグ可能。深さの初期値、Shift、既存接続、満杯時、Esc の仕様を文書化。
- ./build.sh と ./test-browser.sh 83件成功。全54変調先へのマウスイベント試験、重複・満杯・解除・範囲外の保護と表示画像を確認。compare.py 旧187値と192音声一致。旧版を build-backups/pre-091.2N5rK9 へ退避、VST3配置後の diff、署名、check_macros.py、git diff --check 成功。MCP変更なし。実装と配置に残作業・障害なし。起動中のBitwig画面での手動ドラッグは未確認。


### 2026-12-31 PHAZ6 v0.9.0 実装・導入・Bitwig 実機確認完了
- 4マクロ各8接続、54対象。VST3 は Macros.h、PluginProcessor、State、ParametersMapper、PluginData、MacroPanel、FmLab、PresetBrowser、CMakeLists、MCP は Phaz6Macros、BitwigPhaz6、Phaz6Session、Phaz6Tool を更新。両 README、docs/macros.md、docs/bitwig-mcp.md、テストと知見を更新。
- ./build.sh、./test-browser.sh 71件、compare.py 旧187値・192音声、smoke.py、check_mcp_parameters.py、check_macros.py、JDK 21 の Gradle 環境の test bwextension 147件成功。試聴開始時の補間途中の固定を解消。pre-090.FhKkQh に旧版2点を退避し配置、署名・diff・cmp・配置先試験合格。
- 再起動後の空プロジェクト先頭に挿入。check_bitwig_macros.py --play-and-revert で Glass 3接続、0/50/100%、正負の編集、3回のメーターとノートオフ、同梱音色経由の復元、全226値の復元を確認。試験用の本体は残しプロジェクト未保存。依頼範囲の残作業・障害なし。オートメーション記録とマクロ付き .bwpreset の再読込は別途未確認。


### 2026-12-31 PHAZ6 マクロ設計完了
- Bitwig標準機能とMCP・本体の制限を確認。vst/phaz6/docs/macros.md と同 README に4マクロの操作、保存互換、MCP差分と試験条件を記載。.agents/bitwig-mcp.md に知見を反映。python3 で相対リンク、JSON例、54対象、接続数と表示値を確認、git diff --check 成功。設計のみで残作業・障害なし。実装と実機試験は対象外。

### PHAZ6 0.8.1 連続試聴の復元タイムアウト（2026-12-31）

- 旧版の専用トラックで連続操作時に成功直後のパラメーター逆戻りを再現。初回の通知元は未確定。同じ選択を二重処理すると控えを上書きし、復元が履歴を消費する問題と、一時的な一致で成功になる判定を修正。PluginData.cpp、PluginProcessor.h、CMakeLists.txt、Phaz6Session.java、各テスト、両READMEとガイドを更新。
- ./build.sh、./test-browser.sh 59件、smoke.py、compare.py の192音声・既存187値一致、Gradle test bwextension 145件、署名・配置比較成功。旧VST3は build-backups/pre-081.Hz6uou に退避。対応拡張と0.8.1を導入。
- 再起動後 New 1 にて python3 vst/phaz6/tests/check_bitwig_factory.py 'New 1' 0 --bells 成功。5音色のメーターは63/55/51/70/56で編集音色へ各回復元。さらに無音3周15回、TineChimes重複選択でも同じ復元ID。1秒後に186項目の差分ゼロ。プロジェクト保存なし。残作業・障害なし。

### PHAZ6 v0.8 再起動後の実機確認（2026-12-31）

- CLI list の9ツール、project_snapshot と device_chain_list で停止中の空の New 1 を照合。検証用PHAZ6を挿入し python3 vst/phaz6/tests/check_bitwig_factory.py 'New 1' 0 --select-and-play 成功。33バンク1056 ID、Bell 絞込35件、1・32・33・1056番の選択と編集音色への復元を検証。PIANO 3 と TopnTetrgl のメーター44・35、各650msでノートオフ。終了後の別取得でも全186項目の差分ゼロ、停止状態。プロジェクト保存なし。
- 変更は進捗と知見のみ。残作業・障害なし。

### PHAZ6 v0.8 検索・選択・復元の実装と導入（2026-12-31）

- vst/phaz6 の CMakeLists、PluginProcessor、PluginData、State、browser_test、compare、check_bitwig_factory.py、両 README と docs/bitwig-mcp.md を更新。VST3 0.8.0 に一時制御用の Factory Request を追加。bitwig-mcp の Gradle、Phaz6Catalog、Phaz6Session、BitwigPhaz6、Phaz6Tool、McpServerManager、専用テストを更新。両方とも同梱 ZIP の33バンクを使用。
- ./build.sh、./test-browser.sh の54検査（全1056件の音色とバンク一致を含む）、smoke.py、check_mcp_parameters.py、compare.py の既存187値・192条件の音声が一致。Gradle test bwextension と追加テスト後の test 144件成功。git diff --check、py_compile、署名・配置比較成功。旧VST3は build-backups/pre-080.VtvYOT に退避。拡張も退避して配置。Bitwig 実機確認も完了。

### PHAZ6 v0.7 試聴・保存・再読込の実機検証（2026-12-31）

- BitwigPhaz6 と Phaz6Model で文書側の VST3 クラス ID を照合し、BitwigApiFacade は試聴時に製品名を確認。Phaz6SessionTest、check_bitwig_preview.py、docs/bitwig-mcp.md と知見を更新。JDK 21 test bwextension 139件成功。旧版退避・新版配置・cmp・再起動後の6ツール確認成功。
- New 1 で python3 vst/phaz6/tests/check_bitwig_preview.py 'New 1' 1 --replace-scratch-track 0 が成功。MIDI 60・velocity 60・650 ms、元と編集後の選択トラックのピークは各57。11279バイトの一時プリセットを保存。古い版と上書きの拒否、元音色の復元、再読込86整数値完全一致、185正規化値の最大誤差1.27e-8未満、再試聴のノートオフを確認。検証プロジェクトは保存せず。残作業・阻害要因なし。

### PHAZ6 v0.7 試聴・保存の実装と導入（2026-12-31）

- BitwigApiFacade、BitwigPhaz6、BitwigPresetExport、Phaz6Session、Phaz6Tool、McpServerManager に phaz6_audition と phaz6_save_preset を追加。単音の時間指定、ノートオフ予約、選択トラックのメーター、状態の再照合、新規 .bwpreset 保存。VST3 自体は変更なし。
- Phaz6SessionTest、両 README、vst/phaz6/docs/bitwig-mcp.md、tests/check_bitwig_preview.py を更新。JDK 21 の ./gradlew --settings-file local.settings.gradle.kts test bwextension 成功、ハンドラ試験追加後の test も138件成功。旧版を退避し配置、cmp 一致、py_compile と git diff --check 成功。再起動後の実機確認も完了。

### PHAZ6 v0.6 復元精度の再起動後検証（2026-12-31）

- 配置ファイルの cmp と再起動後の CLI list で4ツールを確認。停止中の空の New 1 に2台を配置。python3 vst/phaz6/tests/check_bitwig_mcp.py 'New 1' 0 0 --edit-and-revert --other-track 1 成功。初回の OP2/6 Rate2 は復元前後とも 0.6464646458625793。1秒後も両トラックの185項目が全件厳密一致。再送・競合保護・逆順復元も成功。
- PROGRESS.md から完了記録を移動し .agents/bitwig-mcp.md を更新。プロジェクト保存なし。残作業・ブロッカーなし。

### PHAZ6 MCP v0.5・v0.6 実装・配置（2026-12-31）

- bitwig-mcp の Gradle、BitwigApiFacade、BitwigPhaz6、Phaz6Model、Phaz6Session、Phaz6Tool、McpServerManager、Phaz6SessionTest、両 README、vst/phaz6/docs・tests を更新。Java 21 と ./gradlew --settings-file local.settings.gradle.kts test bwextension で135件成功。拡張を退避・配置し cmp 一致。VST3 0.4.1 は変更なし。
- check_mcp_parameters.py でインストール版全86項目の全整数値を往復し187値一致。再起動後 CLI list で4ツール、検証プロジェクトの2台で86/185取得、計画・複数編集・再送・実値復元と別個体の保護を確認。読込時 float の精度を保つ修正を追加し再配置。再起動後の再検証も完了。

### PHAZ6 Bitwig MCP 制御設計（2026-12-31）

- 設計完了。vst/phaz6/README.md、docs/bitwig-mcp.md、docs/mcp-parameters.json、tests/check_mcp_parameters.py に既存機能、専用ツール案、競合時の復元、試験条件を記録。build/testenv/bin/python tests/check_mcp_parameters.py で 0.4.1 の187件中86項目を照合。リンク・JSON検証成功。
- 実装と導入は対象外。localhost:61169 は接続拒否。実装時は検証プロジェクトで device_chain_list と plugin_parameters の読み取りから開始する。

### PHAZ6 0.4.1 導入（2026-12-31）

- 完了。0.4.0 を vst/phaz6/build-backups/pre-041.zuAZsa に退避し、ユーザー用 VST3 を 0.4.1 に更新。diff -qr、codesign --verify --strict、plutil、build/installed041.py、tests/compare.py で導入先の署名、版、発音、187値の復元と192条件の出力一致を確認。残作業・障害なし。Bitwig 内の操作は未確認。

### PHAZ6 0.4.1 ソース独立化（2026-12-31）

- 完了。vst/phaz6 の CMakeLists.txt、source、assets、libs、scripts、tests、build.sh、test-browser.sh、README.md、UPSTREAM.md、Git 設定を整理。Dexed 本体の取得と差分適用を廃止。旧版は build-backups にアーカイブして6,335ファイルを照合。外部5ライブラリと子2件の復元を空のディレクトリとローカル Git ミラーで検証。
- ./build.sh で新規 arm64 ビルド・再ビルド・署名検証。build/testenv/bin/python tests/smoke.py と tests/compare.py build-backups/PHAZ6.vst3 成功。VST3 ID、187パラメーター、32アルゴリズム×3エンジン×2レートの192件の出力サンプル一致。./test-browser.sh 51項目、画像3件、33バンク1,056音色一致。macOS テスト保存先を build/PHAZ6 に分離して再試験成功。
- 残作業・阻害要因なし。インストール先の0.4.0は変更せず Bitwig 実機操作なし。再開時は README 参照。コミット・プッシュなし。

### PHAZ6 0.4.0 FM Lab（2026-12-31）

- 完了。vst/phaz6/FmLab.h、PresetBrowser.h、phaz6.patch、browser_test.cpp、README.md。6 OP、32経路、3テーマ、専用A/Bボイス、波形・FFT、EXPERT切替。./build.sh と ./test-browser.sh の51項目、画面確認、上流へのパッチ再適用と比較、git diff --check 成功。
- 0.3.0 を build/backup-0.3.0.ldOZ0c に退避後、ユーザー用VST3を更新。diff -qr、codesign --verify --strict、build/check_installed.py で44.1/48 kHz 発音とcutoff復元成功。build/lab_state.py で旧版の187項目が一致（整数パラメーターの正規化は README 参照）。実装・導入の残作業なし。Bitwig 内は未確認。再開時は FM LAB の ALGO 05 で A/B を比較。

### PHAZ6 0.3.0 ブラウザー・導入（2026-12-31）

- 完了。vst/phaz6/PresetBrowser.h、phaz6.patch、README.md、browser_test.cpp、test-browser.sh で常設バー、3列検索、名前による推定分類、試聴、履歴、スター、取消を実装。固定版から再適用後のソース一致、git diff --check、./build.sh、./test-browser.sh の全15チェックと画面確認に成功。
- 0.2.0 は build/backup-0.2.0.LxfJS4 に退避。CID を維持してユーザー用 VST3 を更新。diff -qr、codesign --verify --strict、導入先への smoke.py（187パラメーター、44.1/48 kHz、cutoff復元）成功。実装・導入の残作業なし。Bitwig 内の操作は未確認。再開時は上部 Browse presets から確認。

### PHAZ6 のユーザー用 VST3 導入（2026-12-31）

- 完了。ditto で 0.2.0 arm64 を ~/Library/Audio/Plug-Ins/VST3/PHAZ6.vst3 に新規配置。diff -qr と codesign --verify --strict が成功。vst/phaz6/smoke.py の対象を導入先に替えて実行し、187 パラメーター、44.1/48 kHz の発音、cutoff 復元を確認。導入の残作業・障害なし。Bitwig 内の確認はユーザーが行う。

### PHAZ6 0.2.0（2026-12-31）

- 完了。vst/phaz6 に Dexed 1ed57437 の取得・差分適用とビルド用 build.sh、phaz6.patch、smoke.py、README.md、LICENSE、.gitignore を追加。製品 ID、保存先、ロゴを分離。DSP は維持した。
- ./build.sh で arm64 VST3 を生成。JUCE の moduleinfo.json 生成後に再署名し codesign --verify --strict 成功。build/testenv/bin/python smoke.py で187パラメーター、44.1/48 kHz 発音、別インスタンスで cutoff 復元に成功。上流アーカイブに git apply し差分一致。git diff --check 成功。
- 実装の残作業・ブロッカーなし。Bitwig への導入・実機共存確認は未実施。再開時は vst/phaz6/README.md を参照。コミット・プッシュなし。

### 非ベータ起動エラー解消と MIDI コピー開始通知

- bitwig-mcp.log から createBrowserPanel と clearAllFiltersAction のベータ依存を確認。BitwigApiFacade、McpServerManager、BrowserInventoryTool、MidiCopyTool、XToutchMini.control.js、両 README、開発メモ、PopupSearchTest、MidiCopyToolTest と controller.cjs を更新。通常版ではサイドパネルを登録せず、挿入検索は wildcard と候補名照合に変更。SHIFT＋8 と MCP 直接呼び出しの開始通知を追加。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全116件、標準・個別版の node --check、controller.cjs、git diff --check 成功。導入前に両ファイルをバックアップし個別編集を保持。途中版の起動で追加の beta 依存を発見。修正後に通常終了と再起動を行い、実機で MCP Server started、lsof の 61169 / 61179、engine.log の X-TOUCH MINI 入出力、付属 CLI list で midi_copy_to_clipboard と browser_search の登録、browser_panel_search の除外を確認。クリップボードへの実書込は行わず、実ボタン確認は PROGRESS.md。

### CoreMIDI -304 と MCP 起動の調査

- engine.log、BitwigStudio の直近2ログ、macOS log show、launchctl print、lsof、ioreg を照合。CoreMIDI クライアント作成中に XPC 接続無効、MIDIServer の PID 切替、前回終了値0。USB 排他ログは以前の MCP 動作時にも存在。失敗後は MCP の両ポート未待受。別プロセスの MIDIClientCreate は成功し X-TOUCH MINI 入出力を列挙。MCP は入出力0で直接 CoreMIDI を開かない。設定・実装変更なし。復旧確認は PROGRESS.md。

### X-TOUCH MINI の SHIFT＋上段8 と MCP ベータ設定解除

- XToutchMini.control.js、Companion Tests/controller.cjs、MCP の MidiCopySocket とテスト、拡張定義・起動終了・McpServerManager・MidiCopyTool・BitwigApiFacade・TransportControlTool、両 README と開発知見を更新。ベータ専用の Launcher 進捗・周回数を除外した。
- 最終整理で JS の通信変換と MCP コピー処理を共通化。標準版と個別編集を維持した導入版の node --check、node 'X-TOUCH MINI Companion/Tests/controller.cjs' 対象ファイル、JDK 21 の ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension（115件）、git diff --check 成功。合成ボタンとビルド済み Java 受信部をループバック接続し70ノート通知を確認。
- 両現行ファイルに .before-shift8-20261227121405.backup を作成し導入、cmp 一致。再起動後の実機確認は PROGRESS.md に記録。

### MIDI Copy の MCP 移植・導入

- bitwig-mcp の MidiCopy、MidiCopyTool、BitwigApiFacade、McpServerManager、対応テスト2本、README と開発知見を更新。既存 midi-copy/ は git diff --exit-code で差分なし。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension が112件全成功。ビルド版の合成 JSON が既存 JS の validatePayload を通過。差し替え前に BitwigMCP.bwextension.before-midi-copy-20261227120250.backup を作成し、導入後 cmp 一致。再起動後、付属 CLI の midi_copy_to_clipboard が実機で70ノート・32拍の成功を返した。貼り付けは未確認。

### MIDI Copy の MCP 移行案

- 調査完了。head と rg で Python の UDP 分割復元・検証、Java の外部プロセス利用を照合。既存ブリッジを専用ツールから呼ぶ案と Java 移植の差を整理。進捗記録のみ、残作業・障害なし。

### 上段8からの外部起動可否

- 完了。rg で導入版と標準版、同梱 API、Java の ProcessBuilder 使用例を照合。知見を x-touch-mini.md に記録。実装変更・残作業・障害なし。

### MIDI コピーのパネル依存確認

- 完了。rg と sed で midi-copy の送受信、README、x-touch-mini/script を照合。Python の EXPORT 要求と pbcopy はパネルから独立。物理ボタンのコピー割当は未実装。進捗記録のみ、残作業・障害なし。

### 評価パネルからの MIDI コピー起動可否

- 調査完了。rg と tail で Companion の Panel.swift、VoiceProbe.swift、midi-copy/bridge/copy_from_bitwig.py を確認。Process で既存の Python を起動し終了値と出力を表示可能。変更は進捗記録のみ。障害・調査残なし。実装する場合は共通ヘッダーへの追加と実機での選択維持確認から。

### 自動検索タグの実機導入と本番反映

- 完了。旧拡張と両 SQLite をローカルの backups/before-search-tags-20261227-102343 に退避。BitwigMCP.bwextension を差し替え、cmp 一致。通常終了後の再起動で元のプロジェクトと tools/list の検索・推薦3定義を確認。
- preset_index refresh で35,109件を再利用、変更・削除・エラーなし。sample_index_search で6,189件を処理。タグありは各24,125件、6,187件。両DBで未処理0、JSON全件有効、integrity_check は ok、foreign_key_check は0件。既存の通常テーブルはバックアップと双方向 EXCEPT で差分なし。
- 幻想的なパッド、シティポップのエレピ、Kawaii Future Bass のキック、Pluck 推薦の実機応答を確認。残作業・障害なし。

### 検索タグ Phase 1〜4

- 実装完了。bitwig-mcp の tools/build_search_tags.py、search-tags.json、SearchTags、SearchTagStore、PresetTags、SampleTags と両索引・検索・推薦・MCP スキーマ、テスト、README と tools/SAMPLE_SEARCH.md、.agents/bitwig-mcp.md を更新。英日対訳497件、補足14語、連想42件。SQLite に根拠別のタグを差分保存し、ジャンル別音響適合度と分けて順位付け。
- JDK 21 で `./gradlew --offline --settings-file local.settings.gradle.kts test bwextension` が108件成功。混在検索の表示と未測定プレビューの不具合を修正済み。JSON再生成・拡張内の辞書一致、git diff --check 成功。ビルドした拡張を使った一時DBでタグありはプリセット24,125/35,109件、サンプル6,187/6,189件。日本語検索と順位を検証。聴感上の精度は未評価。
- 依頼範囲の残作業・障害なし。実機導入、本番索引更新、AI解析は未実施。導入時は既存拡張を退避し、差し替え・Bitwig再起動後に preset_index の refresh と sample_index_search を実行して確認する。

### プリセット・サンプルへの検索タグ自動付与の検討

- 検討完了。名称・既存測定値・用途別の推定を分ける案を提示し、[Bitwig MCP](../bitwig-mcp.md) に既存の検索規則とパスの注意点を追記。実装・索引の変更なし。
- sqlite3 -readonly と Python 3（SQLite mode=ro）で集計。ジャンル・感情・雰囲気・世界観の英語名を NFKC・小文字化し英数字の連続語で照合。名称のみ→フォルダ・バンク込みの一致行数は保存版 1250→3363、ネイティブ 1599→2686、サンプル 400→3841。適合精度は未評価。git diff --check で差分を確認。
- 検討の残作業・障害なし。実装に進む場合は書き込みなしの候補出力から始め、素材種別ごとに誤付与と検索上位を評価する。

### プリセット・サンプル検索タグの英日対応を記録

- 完了。前回の候補を [検索タグ](../search-tags.md) に整理し、[Bitwig MCP の知見](../bitwig-mcp.md)からリンクした。14分類497件、日本語の連想42件、補足14語。検索実装と索引は変更していない。
- Python 3 で表の列・件数、連想先の対訳、相対リンクと見出し、行末空白を確認し、git diff --check も通過。残作業・障害なし。追加時は対応表と連想先を再照合する。

### NeuralNote CLI の作業ルールをルートに統合

- 状態：作業中。
- 目的：ルートの `AGENTS.md` に NeuralNote CLI 固有の実装方針と知見を含め、既存の Bitwig MCP と macOS の指示を維持する。
- 完了条件：ルートから CLI の作業ルールと進捗ファイルを確認でき、重複した指示がない。
- 次の手順：既存の共通ルールと CLI 固有の指示を照合して統合する。
- 変更済み：共通の進捗・知見のルールと NeuralNote CLI 固有の実装方針・推論の知見をルートに統合した。重複を解消するため `neuralnote-cli/AGENTS.md` を削除し、CLI の既存進捗の保存先は維持した。
- 次の手順：リンクと指示の重複、Git の差分を確認する。
- 検証：Python で Markdown の相対リンク、行末の空白、CLI の指示の一元化、Bitwig MCP と macOS の指示を確認。 `git diff --check` は成功。
- 変更ファイル：`AGENTS.md`、`PROGRESS.md`、`neuralnote-cli/AGENTS.md`（削除）。
- 状態：完了。残作業・ブロッカーなし。

### 旧 NeuralNote-CLI ディレクトリの削除可否確認

- 状態：確認中。
- 目的：移行元を削除しても CLI の動作と作業資産に影響がないかを調べる。
- 次の手順：Git 履歴、移行済みファイル、ビルド時と実行時の参照を照合する。
- 状態：確認完了。
- 結果：旧ディレクトリのローカル削除は CLI の動作に影響しない。移行先にソース、文書、旧作業記録、検証データがあり、CMake キャッシュとコンパイル設定に旧ディレクトリの参照はない。CLI のバージョン表示と Voice の列挙が成功。旧 Git 履歴は README の初期コミットのみで、ローカルの origin/main と一致する。
- 残作業：移行先のファイルは未追跡でコミットがない。GitHub 上の旧リポジトリも整理する場合は、先に移行先の保存と検証データのバックアップを確認する。GitHub 側の状態は未確認。
- 変更ファイル：移行元の `WORK_PROGRESS.md` と移行先の `PROGRESS.md` に結果を記録した。削除は実行していない。

### Bitwig MCP ソース統合とオーディオ編集

- 状態：完了。上流 0.20.0 のソースを `bitwig-mcp/` に統合し、macOS・アレンジャー互換、MIDI ノート挿入、オーディオ分割とバウンスを反映した。
- 現行ビルドは `bitwig-mcp/build/extensions/BitwigMCP.bwextension`。インストール済み拡張とバイト単位で一致。差し替え前の稼働版は Extensions の `BitwigMCP-before-audio-tools.bwextension.backup`。
- 実機：Bitwig 6.2 Beta 3 の検証用コピーで、172〜204 拍のボーカルを 188 拍で分割。再分割は `changed:false`、2クリップにまたがるバウンスは拒否。172〜188 拍のバウンス・イン・プレイスは同じトラックで WAV に置換し、出力パスを読み戻した。143 BPM の16拍に対応する 6.713288 秒の非無音 WAV を確認。

### Bitwig MCP のプロジェクト保存

- 状態：完了。project_save を追加して変更クラスをコンパイルし、Bitwig を再起動。検証用コピーで保存前後の SHA-256 と名前不一致の拒否を確認。README に使い方を記載。

### Bitwig MCP の基本編集操作

- オーディオクリップとキューマーカーの一覧、Undo／Redo、任意指定の MIDI 差し替えを追加。変更クラスをコンパイルし導入済み。現在の Bitwig は終了時に元プロジェクトの保存確認を表示したため、再起動とコピーでの実機検証は保留。

- 実機検証完了。再起動後の検証用コピーでオーディオ一覧・マーカー取得、MIDI差し替え、Undo／Redo、元クリップの復元を読み戻した。名前不一致・既存区間への通常挿入の拒否も確認。

## 楽曲プロジェクト「パンピー最強説♡」

### 作業ルールの整備

- 状態：完了
- 目的：作業で得た知見を自動で蓄積し、セッションが終了しても途中から再開できるようにする。
- 成果物：`AGENTS.md` に知見の追記と進捗の保存・再開ルールを記載し、このファイルを進捗の保存先として作成した。
- 確認：両ファイルの記載と、進捗の保存先が一致していることを確認した。
- 残作業：なし。

### Bitwig MCP の導入

- 状態：完了。修正版で起動と接続を確認済み。
- 完了条件：Bitwig の拡張機能と Codex の MCP 設定を導入し、MCP ツール一覧が取得できることを確認する。
- 確認済み：Bitwig Studio 6.2 Beta 3。March7-code/Bitwig-mcp 0.20.0 の配布ファイルを SHA-256 で照合してユーザーの Extensions フォルダへ配置し、`codex mcp get bitwig_mcp` で登録を確認した。
- 障害：Bitwig の設定を開いたが、UI 自動操作で「コントローラー」に切り替わらなかった。
- 次の手順：Bitwig の「設定 → コントローラー」で Bitwig MCP を追加して有効化し、`http://localhost:61169/mcp` で MCP の初期化と `tools/list` を確認する。

- 追加確認：配布元の 0.20.0 のソースで、Hardware Vendor が `March7-code`、Product が `Bitwig MCP Server` であることを確認した。

- 接続確認：ユーザーが Bitwig 側でコントローラーを追加。画面上の設定は localhost:61169 だが、MCP の初期化要求は接続拒否となり、同ポートの待ち受けも確認できなかった。次はコントローラーのログを確認する。

- 起動エラー：Bitwig 画面に NoClassDefFoundError: java/awt/image/RenderedImage と表示。
- 原因を確認：この Mac の Bitwig Studio 6.2 Beta 3 同梱 Java のモジュール一覧に java.desktop がなく、RenderedImage をロードできない。配布元の公開リリースは 0.20.0 のみ。次は互換版の利用可否、または別実装への切り替えを検討する。

- 修正調査：0.20.0 の ArrangementController が起動時に AWT ベースの ArrangementPianoRollRenderer を生成することを特定。
- 修正：起動時の AWT レンダラー生成を、PNG ツール呼び出し時に移動。java.desktop のない環境ではその機能に明示的なエラーを返す。ソース差分は bitwig-mcp-macos.patch。
- 検証：Bitwig 同梱 Java で元のクラスは java/awt/Stroke の読み込みに失敗。修正版ではコントローラーの生成に成功し、PNG 呼び出しは明示的なエラーを返した。
- 適用：ユーザーの Extensions 内の拡張を修正版に差し替え、元のファイルを BitwigMCP-0.20.0.original.jar.backup に保存した。
- 残作業：プロジェクトを保存して Bitwig を再起動し、localhost:61169/mcp の初期化と tools/list を確認する。稼働中の Bitwig を差し替え直後に確認した時点では接続が拒否された。

- 接続確認完了：Bitwig 再起動後、localhost:61169/mcp で初期化と tools/list に成功し、27件を取得。修正版の起動を確認した。PNG 生成は同梱 Java の制約で利用不可。

### Bitwig MCP の読み取り動作確認

- 状態：完了
- 完了条件：現在のプロジェクトを編集せず、MCP の読み取りツールを実行して応答を確認する。
- 成功：プロジェクト概要、トラック一覧・詳細、シーン一覧・クリップ照会、デバイス詳細。
- 失敗：arrangement_get_note_clips が Bitwig 内部 API の DGJ.mSv() で BITWIG_API_ERROR を返した。
- 保全：保存済み .bwproject の SHA-256 が実行前後で一致した。編集・保存・再生の操作は実行していない。

### アレンジャーの読み取りエラー修正

- 状態：完了
- 完了条件：原因を特定し、安全に修正できれば読み取り専用で再検証する。
- 原因：Bitwig MCP はアレンジャー読み取りをプロジェクトの処理スレッドへ渡すため、Bitwig の内部メソッド DGJ.mSv() を名前で検索していた。6.2 Beta 3 にそのメソッドはなく、処理はクリップ取得より前に失敗する。
- 修正：旧メソッドが存在しない場合、6.2 Beta 3 の V_() と同期ディスパッチ EsT(Runnable) を使用する。パッチは bitwig-mcp-arranger-dispatch.patch。Bitwig 同梱 Java の模擬テストで旧経路と新経路の呼び出しを確認。
- 適用：Extensions の BitwigMCP.bwextension を差し替え、差し替え前の版を BitwigMCP-before-arranger.jar.backup に保存した。
- 再開：Bitwig の再起動後、arrangement_get_note_clips を detail=summary と detail=notes で読み取り検証する。稼働中の Bitwig は差し替え直後も旧メソッドのエラーを返したため、再起動が必要。プロジェクトは編集・保存していない。
- 再起動後の実機検証：対象プロジェクト「パンピー最強説♡」を確認。旧 DGJ.mSv() エラーは出なくなったが、detail=summary は null 参照による BITWIG_API_ERROR を返した。detail=notes は概要の track_index と clip_index が必要なため、ノートの取得結果は未検証。保存済み .bwproject の SHA-256 は前後で一致し、編集・保存・再生は行っていない。

- null 参照の原因：Bitwig のログで dispatchDocumentRead の Method.invoke に null のレシーバーが渡ったことを特定。V_() は呼び出し側スレッドのディスパッチャーを参照するため、MCP ワーカーでは null。6.2 Beta 3 ではドキュメント固有の nis() から取得するように修正し、模擬テストで両経路を検証した。
- null 修正版をインストール済み。差し替え前の拡張は Extensions/BitwigMCP-before-null-fix.jar.backup に保存した。
- 実機検証待ち：Bitwig のプロジェクト名に未保存の変更を示す * が表示されている。再起動後にクリップ概要を取得し、応答の track_index と clip_index を使って MIDI ノート詳細を取得する。差し替え前に保存済みプロジェクトの SHA-256 が前回と一致することを確認した。

- 実機検証完了：再起動後にアレンジャーの MIDI クリップ概要（3トラック、6クリップ）を取得。概要の index を使い、Grand Piano の Voice（トラック2、クリップ0）の MIDI ノート詳細37件を取得し、概要の件数と一致することを確認した。編集・保存・再生は行っておらず、実行前後で .bwproject の SHA-256 は一致した。

### ボーカルから Grand への MIDI 変換の実行可能性

- 状態：完了（実行可能性の確認。NeuralNote から Grand までの一貫試験は未実施）。
- 実機検証：52.1.1.00（A2/B2 境界）でハサミツールによる分割を確認。別試行で 44.1.1.00 から始まるボーカルクリップのインプレイスバウンスを確認。試行中に描画ツールで一時クリップができた操作も含め、編集は取り消した。保存前後の比較ではなく、検証前後で保存済み .bwproject の SHA-256 が一致。bounce フォルダは既存 WAV 4 本。
- 配置先：Grand は 2 本。上段（MCP index 2）は Voice が 4 クリップ、下段（index 3）はイントロに 1 クリップ。上段の 44.1.1.00（A2）以降に既存 MIDI はない。間奏と間奏2は処理対象外。C1 は間奏2の開始位置での境界確認が必要。
- 障害：対象トラックの AudioFX は NeuralNote として MCP から確認できたが、リモートコントロールなし。プラグインウィンドウ表示を切り替えても自動操作から編集画面を取得できなかった。音声投入・採譜・MIDI ドロップの実機確認は未実施。
- 再開手順：NeuralNote の編集画面を操作できる状態にし、44–52 小節の A2 を試験用にバウンスして投入。上段 Grand の 44.1.1.00 に出力 MIDI を置き、MCP の arrangement_get_note_clips で位置とノート数を確認する。

### A2 の MIDI 変換試験

- 状態：進行中。
- 完了条件：44.1.1.00〜52.1.1.00 だけをバウンスし、NeuralNote の MIDI を上段 Grand の 44.1.1.00 に置いてノートを確認する。
- 次の手順：52.1.1.00 で分割し、左側の A2 だけをバウンスする。
- 進捗：ハサミで 52.1.1.00 に分割し、44.1.1.00 開始・8 小節の左クリップを選択。Cmd+B で `bounce/0 Lead Vocals_143bpm-bounce-4.wav` を生成した。
- 次の手順：NeuralNote に bounce-4.wav を読み込ませ、変換結果を上段 Grand に配置する。
- 検証：afinfo で WAV の長さ 13.426576 秒（143 BPM の 32 拍）、44.1 kHz、24 bit、ステレオを確認。
- 状態：バウンス完了。変換・配置は保留。インストール済み NeuralNote VST3 は 2.0.0。Bitwig 本体の AX に編集ウィンドウが出ず、別プロセスのプラグインホストへの接続はタイムアウトした。WAV はプロジェクト内にあり、分割・バウンスは開いている Bitwig 上に残した。プロジェクトの保存は実行していない。
- 再開手順：NeuralNote で bounce-4.wav を読み込み、出力 MIDI を上段 Grand の 44.1.1.00 に配置し、MCP で開始位置とノート数を照合する。
- 再開：ユーザー提供の操作経路は Bitwig の Current Project > bounce から WAV をドラッグ、または NeuralNote の Load Audio File。ファイルブラウザーから直接投入できるか試す。
- 確認：Bitwig の Current Project > bounce を選択し、右下の一覧に 0 Lead Vocals_143bpm-bounce-4.wav を表示できた。NeuralNote のウィンドウ表示はオンだが、取得できる Bitwig 画面に別ウィンドウが含まれず、ドロップ先や Load Audio File を特定できていない。次は浮動ウィンドウの位置を画面で確認し、WAV を投入する。
- ユーザー画像で NeuralNote v2 の Load audio file、Transcribe、Drag MIDI out、および Export Tempo 143 を確認。画像はプラグイン単体で、デスクトップ上の位置は画像から特定できない。
- 添付 PNG の kMDItemScreenCaptureGlobalRect から撮影位置を確認し、WAV ドロップ、Transcribe、Grand へのドラッグを試した。浮動ウィンドウの操作結果は取得できず、MCP で上段 Grand に 44 小節目の追加がないことを確認。次は NeuralNote から A2.mid をプロジェクト内の bounce に書き出せれば、そのファイルを Bitwig のファイルブラウザーから配置できる。
- 補足調査：Bitwig Control Deck v1.2.1 の公開仕様を確認。VST パラメーターの読み書きはあるが、外部プラグイン編集ウィンドウの取得・操作や NeuralNote 専用の WAV 読み込み・変換・MIDI 書き出しは公開機能として確認できない。導入・実機試験は未実施。
- 拡張可否の調査：外部プラグインの表示・非表示を行う Bitwig 拡張の公開実装を確認。macOS ScreenCaptureKit はウィンドウ ID・所有アプリ・矩形で対象ウィンドウだけをキャプチャできる。NeuralNote ホストの実機キャプチャを最初の検証条件とする。修正の実装・適用は未着手。

### NeuralNote 浮動ウィンドウ補助プログラムの実機検証

- 状態：進行中。
- 完了条件：NeuralNote のウィンドウを取得し Load audio file のファイル選択を確認。成功時は A2 を変換し上段 Grand の 44.1.1.00 に置いて MCP で照合。
- 次の手順：macOS のウィンドウ一覧・キャプチャと入力権限を検証する。
- 検証：補助プログラムはサンドボックス外で画面収録とアクセシビリティ権限を確認。Bitwig のデバイス表示ボタンを押し、別プロセス Bitwig Plug-in Host ARM64 が所有する NeuralNote を特定し、ScreenCaptureKit で編集ウィンドウ単体を取得した。
- 検証成功：対象ウィンドウの実画像から Load audio file を押し、同じホストプロセスに Select Audio File が出現したことを確認。次は A2 の WAV を指定する。
- A2 のファイル名と 13.43 秒の波形を NeuralNote で確認し、Transcribe を実行した。次は採譜結果を確認し、上段 Grand の 44.1.1.00 にドラッグする。
- NeuralNote Medium / Voice で 89 ノート（G3–A4）を生成。直接ドラッグは MCP 上で追加なし。Export MIDI out で `bounce/A2.mid` を保存し、標準 MIDI ファイルと確認。次は Bitwig のファイルブラウザーから配置する。
- 結果：浮動ウィンドウ取得、Load audio file、A2 の採譜、MIDI 保存まで成功。元の `bounce/A2.mid` を保持。Bitwig 内ファイルブラウザー、Finder、NeuralNote からの操作で上段 Grand に新規ノートクリップを確認できなかった。単一トラック試験ファイルは作業用一時ディレクトリに移した。
- 自動承認レビュー：既存ランチャーシーンに対する既定 replace の書き込みは、アレンジャーへの配置を超えるため拒否。ランチャーは変更していない。
- 状態：ウィンドウ検証と変換は完了、配置は保留。上段 Grand は MCP 読み取りで既存 4 クリップ。プロジェクト保存は未実施。次は A2.mid を通常操作で 44.1.1.00 に置き、track_index 2、start_beat 172、ノート数 89 を確認する。
- 補助プログラムのソース：`bitwig-plugin-window.swift`。ビルドは `swiftc -parse-as-library bitwig-plugin-window.swift -o /private/tmp/bitwig-neuralnote/window`。既存 MCP の導入や拡張の差し替えは行っていない。

### MIDI ファイルからアレンジャーへの直接挿入

- 状態：進行中。
- 完了条件：指定トラック・開始位置へ標準 MIDI ファイルのノートのみを挿入し、テンポ情報を適用しない MCP ツールを実装して検証する。
- 次の手順：既存の拡張ソースと Bitwig API の挿入経路を調べる。
- Bitwig 6.2 Beta 3 の内部 API に Factory.createNoteClip / createInstrumentNote と ClipTimeline.addEvent が存在。addEvent は重複区間を消去し得るため、実際のクリップ範囲で重複を検査してから挿入する。同梱 Java に java.desktop がないため、PPQ の SMF を java.base で読んでノートのみ抽出する。
- 実装済み：`arrangement_import_midi_notes` に midi_path、track_index、start_beat を指定。PPQ の SMF 0/1 からノートだけを抽出し、対象インストゥルメント／ハイブリッドトラックへ既存クリップとの重複を拒否して追加。成果物は bitwig-mcp-arranger-midi-import.patch と同名の bwextension。
- 検証：既存修正込みの拡張をコンパイルできた。Bitwig 同梱 Java で A2.mid の 89 ノート、最終ノート終端 32.0322916667 拍を確認。Bitwig 内部のノート生成 API でチャンネル・音程・開始・長さ・ベロシティの引数順を実測した。次は拡張を導入して MCP の実機書き込みを検証する。
- 修正版を Extensions に導入し、導入前の拡張を BitwigMCP-before-midi-import.jar.backup として保全。稼働中の Bitwig で新ツールが見えるかを確認する。
- コントローラーの無効化で待ち受け停止、再有効化で旧ツールが復帰。ファイル差し替え後もプロセスが旧クラスを保持することを確認。プロジェクトに未保存の変更（*）があるため、保存とアプリ再起動の判断をユーザーに確認中。
- 追加検証：同梱 Java で SMF 0/1、テンポ・拍子を無視した拍位置、ランニングステータス、チャンネルとベロシティ、不正な SMPTE・切断ファイルの拒否を確認。成果物と導入済み拡張の SHA-256 は一致。開いているプロジェクトは保存しておらず、ディスク上の SHA-256 は作業前と一致。再起動後の実機挿入は未検証。
- パッチの適用確認：既存の macOS／アレンジャー互換修正を適用済みのソースに対し `git apply --check` が成功。
- 再開：ユーザーが Bitwig を再起動。対象プロジェクトと新ツールを確認し、A2.mid を上段 Grand（index 2）の 44.1.1.00（172 拍）へ直接挿入。開始位置と 89 ノートを読み取りで検証する。
- 新ツールの登録を確認。初回の実機挿入は内部 API の cyZ が null のため失敗。既存の Grand クリップを再確認し、ログのスタックから失敗箇所を特定する。
- 初回の null は Bitwig の cAy が編集トランザクションを取得できずに発生。Bitwig 6.2 Beta 3 の DGJ.pjD(Runnable) が cyQ の編集トランザクションを開始することを確認し、既存のプロジェクト API 編集スコープをその内側で呼ぶよう修正した。
- 修正：pjD はイベント末処理を予約し得るので、同期処理として Bitwig 本体の uIz() → cyZ.appendChanges(Runnable) → finally hIy() を使用。ビルドとパッチを更新した。
- 再開依頼：修正版の起動状態を確認し、A2 を上段 Grand の 172 拍に挿入。89 ノートを別の読み取りで照合する。
- 完了：修正版で `bounce/A2.mid` のノートだけを上段 Grand Piano（アレンジャー index 2）に直接挿入。MCP の別読み取りでクリップ A2（index 4）の開始 172 拍＝44.1.1.00 と詳細 89 ノート（G3〜A4）を照合。上段は既存 4＋新規 1、下段は既存 1。Cmd+S で保存した。

### ツール類のリポジトリ移動

- 状態：進行中。
- 完了条件：bitwig-production-tools の実体を確認し、曲フォルダにある MCP パッチ、ビルド、画面操作補助の作業ファイルを移動して参照を更新する。
- 移動先：`~/Documents/GitHub/bitwig-production-tools`。空の Git リポジトリであることを確認。今回作った5ファイルが対象。NeuralNote CLI は隣の独立したリポジトリに存在する。
- 状態：完了。パッチ3件を `bitwig-mcp/patches/`、ビルドを `bitwig-mcp/`、補助ソースを `macos/` に移動し、全5件の移動前後の SHA-256 を照合した。曲の素材・プロジェクト、インストール済み拡張、独立した NeuralNote CLI リポジトリは移動対象外。コミットやプッシュは未実施。

### ツールリポジトリの AGENTS.md

- 状態：進行中。
- 完了条件：bitwig-production-tools に作業ルール、ツールの構成、ビルドと実機検証で確認した事項を記載する。
- 状態：完了。リポジトリ直下に AGENTS.md を作成し、CLI 固有指示、進捗・知見、パッチ適用順、導入と実機検証、MIDI 取り込み、macOS 補助ツールのルールを記載した。配置先の内容を原稿と照合し、Git 上で新規ファイルであることを確認した。

### NeuralNote CLI による A2 の実機検証

- 状態：進行中。
- 完了条件：移行先の CLI で A2 WAV を Voice・143 BPM で変換し、別ファイルに生成された MIDI の内容を独立して確認する。
- 状態：完了。移行先のビルド済み NeuralNote CLI を `transcribe`（143 BPM、Voice、CPU、既定 Medium）で実行し、A2 WAV から `bounce/A2-neuralnote-cli.mid` を生成。独立 SMF 読み戻しで形式0、960 PPQ、87ノート、G3〜A4、先頭0.000拍・終端32.000拍を確認。プラグイン版 `bounce/A2.mid` は89ノート・先頭0.715拍・終端32.032拍。Bitwig の配置は変更していない。

### Bitwig MCP ソース統合とオーディオ編集

- 状態：完了。
- 完了条件：ツールリポジトリに upstream 0.20.0 のソースを加え、既存修正を反映し、MCP のオーディオ分割とバウンス・イン・プレイスを実装・検証する。
- 上流取得済み 0.20.0 を作業ディレクトリへ展開し、既存互換修正と MIDI 挿入をソースに含めた。ネイティブの分割・バウンス処理を呼ぶ2ツールをコンパイル。楽曲のコピーを作り、実機で境界と WAV の出力を検証する。
- 実機検証の前提：現在の曲に未保存の変更があり Bitwig の終了をキャンセル。保存・再起動の判断を確認中。コピーに対する書き込みはまだ実行していない。
- 再開：検証用コピーで新ツールの登録を確認。最初の分割はクリップをトラック選択へ渡して拒否された。XRy.aMd() のエディターコンテキストから vfK() でクリップ選択を取得するよう修正し、再ビルドする。
- 修正：アレンジャーエディター UPV の gk_() がクリップ操作の VtL を返すことを確認し、現在の画面選択と独立してクリップを指定する経路に変更した。
- ソース統合は完了。旧パッチ3件と旧拡張を Git 履歴を残して作業ツリーから退避し、README/AGENTS と現行のビルド配置を更新。現行ビルドと Extensions のインストール済みファイルは一致。Bitwig の検証用タブの保存確認で再起動が止まったため、テスト用タブを閉じて再起動する操作をユーザーに依頼した。続きは MCP の project_snapshot が MCP Audio Test の場合だけ track 1 の 188 拍分割・172〜188 拍のバウンスを試す。
- 再開：ユーザーが Bitwig を再起動。コピーを開き、188 拍で分割し、172〜188 拍だけをバウンスして実機確認する。
- 実機再開：コピーを開いてエンジンを有効化。188 拍の分割は「想定した両クリップ範囲がない」と応答。操作後の実際のクリップ範囲を調べる。
- 実機：分割は失敗。A2 全体のバウンスは WAV（13.426576 秒）を生成したが、MCP の直後の読み戻しはエラー。分割はハサミの処理へ差し替え、バウンスは反映後に読み戻す。
- 修正ビルド：Bitwig のハサミ処理 oUY を呼ぶよう変更。バウンス後は新しい WAV がクリップに反映されるまで最大5秒読み直す。次に導入・再起動してコピーで再試行。
- 修正版をリポジトリと Extensions へ配置。承認済みの元プロジェクトの既存変更を保存した。検証操作はコピーでのみ実行。
- 再起動後のハサミ呼び出しで、クリップ用 VtL とハサミの fYq が型不一致。Bitwig のアレンジャー用アクションと同じ、レーンと La3 プロバイダーを渡すよう修正して再ビルド。
- 実機：分割成功。track 1 で 188 拍に境界ができ、左端172拍・右端204拍を MCP が確認。次に左側だけをバウンスする。
- 実機：188 拍の再分割は changed:false。172〜204 拍の要求は正しく拒否。172〜188 拍のレンダーはコピー内に WAV（6.713288 秒）を生成したが、クリップへの差し替え確認が失敗。ネイティブのバウンス設定を調査する。
- 画面で旧バウンス呼び出しが新規トラックを作ったことを確認。Cmd+B に対応する VtL の置換コマンドに切り替えて再ビルド。次に再起動し、左クリップの WAV 参照を確認する。
- 実機：最終ビルドでバウンス成功。track 1 の 172〜188 拍のクリップがコピー内 bounce-7.wav を参照することを MCP が読み戻した。afinfo で 6.713288 秒・44.1 kHz・24-bit ステレオ 296056 フレーム、PCM が無音でないことを確認。
- 完了：同じコピー上で、A2 の 48 小節目での分割と 44〜48 小節のバウンス・イン・プレイスを確認。以前のレンダー試行で追加されたトラックは検証用コピーに残っている。
- 最終バウンスは実機上のクリップ参照と WAV を確認。最終状態の .bwproject 保存はファイルの更新時刻で確認できなかったため、成功判定は実機と WAV の読み戻しに基づく。

### A2 の MIDI 配置

- 状態：進行中。元プロジェクトの上段 Grand Piano の44小節目に A2 の採譜を配置し、開始位置とノート数を読み戻す。既存クリップを確認してから編集する。
- 配置完了。既存の NeuralNote CLI 版を使用し、元プロジェクトの上段 Grand Piano（index 2）に A2 を挿入。MCP の独立読み戻しで 172〜204 拍（44〜52小節）、87ノート、G3〜A4 を確認。
- 状態：完了。Cmd+S の直後に元プロジェクトファイルの更新時刻を確認。

### Bitwig MCP のプロジェクト保存

- 状態：進行中。既存の保存ツールの有無を確認し、未実装なら保存 API を元ソースへ追加する。コピー上で更新の保存を確認する。
- 保存ツールは未登録。Bitwig の Save アクションを呼ぶ project_save を追加し、変更クラスのコンパイル成功。導入後、コピーへの保存と名前不一致の拒否を検証する。
- 実機：コピー上の180拍分割を未保存の状態で行い、名前不一致は拒否。project_save 成功直後に .bwproject の SHA-256 が変わったことを確認。
- 状態：完了。Bitwig 再起動後に project_save を登録済み。検証は既存コピー上のみ。実機で名前チェック、Save の呼び出し、ファイルの更新を確認。

### Bitwig MCP の標準 DAW 機能監査

- 状態：完了。稼働中の全31ツールの tools/list と登録ソース、引数の enum・処理範囲を照合。既存プロジェクトの保存、再生停止、Launcher のシーン／MIDI 編集、Arranger のノート読取／MIDI 挿入／オーディオ分割・バウンスを確認。専用 API がない主要工程は録音、アレンジャーの一般クリップ編集とオーディオの一覧・挿入、ルーティング、ミックス／ステム書き出し、Undo/Redo。監査は読み取りのみ。

### Bitwig MCP の基本編集操作

- 状態：完了。オーディオクリップ・キューマーカー読み取り、Undo／Redo、既存 MIDI の安全な差し替えを優先して実装・検証する。
- オーディオ一覧、キューマーカー一覧、Undo／Redo と明示的な MIDI 差し替えを実装。変更クラスのコンパイル成功。コピーにて実機検証する。
- 修正版を導入。元プロジェクトに未保存の変更があるため終了をキャンセル。保存と再起動の確認待ち。実機検証は /private/tmp/check-bitwig-standard.py を使用。
- 再開：再起動後に4ツールと差し替え引数の登録を確認。コピーを開いて実機試験を開始。
- 実機検証完了。コピーのリードボーカルで9クリップと素材パスを取得。キューマーカーの A2（先頭空白を保持）は172拍、B2 は204拍。クリップ名を指定した差し替えで2ノートを確認し、Undo／Redo と最後の Undo による元クリップの復元を独立読み戻しで確認。名前不一致・重複挿入も拒否。元プロジェクトへの編集なし。

### A2 以外のリードボーカル MIDI 化の事前調査

- 状態：進行中。元プロジェクトへの書き込みなしで、対象区間、元素材、既存 MIDI との重複、MCP／CLI の完結条件を確認する。
- 元プロジェクトでリード index 1、Grand 上段 index 2、143 BPM・4/4。B2 以降に既存 MIDI の重複なし。イントロは音声境界が複数、C1 は既存 MIDI が区間外に延びている。既存 A1 WAV から書き込みなしで CLI 採譜を検証する。
- 状態：完了。B2・C2・D1・E1・F1・G1・H1・C3・アウトロは上段 Grand に既存 MIDI の重複なし。Break の扱いは未指定。A1/B1/C1/イントロは既存 MIDI があり、C1 は区間を越え、イントロは開始位置が異なる。既存 A1 WAV に CLI を実行して一時ディレクトリに114ノートを書き出した。元プロジェクトの編集・保存は行っていない。

### B2 以降9パートの採譜と配置

- 状態：進行中。元プロジェクトで B2、C2、D1、E1、F1、G1、H1、C3、アウトロを分割・バウンスし、NeuralNote CLI で採譜。上段 Grand Piano への配置を独立照合して保存する。間奏、Break および A2 は処理対象外。
- 開始前に9パートの境界と配置先の空きを確認。中間記録は /private/tmp/bitwig-vocal-nine.pvLop9。
- 224 拍の分割を確認（changed=True）。
- 256 拍の分割を確認（changed=True）。
- 264 拍の分割を確認（changed=True）。
- 296 拍の分割を確認（changed=True）。
- 312 拍の分割を確認（changed=True）。
- 348 拍の分割を確認（changed=True）。
- 380 拍の分割を確認（changed=True）。
- 412 拍の分割を確認（changed=True）。
- 416 拍の分割を確認（changed=True）。
- 448 拍の分割を確認（changed=True）。
- 456 拍の分割を確認（changed=True）。
- 488 拍の分割を確認（changed=True）。
- B2 の 204〜224 拍をバウンス。0 Lead Vocals_143bpm-bounce-5.wav
- C2 はバウンス応答がエラーだが WAV が生成されたため、再操作前にクリップ参照と尺を照合して回収する。
- B2 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-5.wav
- C2 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-6.wav
- D1 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-7.wav
- E1 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-8.wav
- F1 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-9.wav
- G1 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-10.wav
- H1 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-11.wav
- C3 のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-12.wav
- アウトロ のバウンス参照と範囲を照合。0 Lead Vocals_143bpm-bounce-13.wav
- 9区間のバウンス参照とWAV尺を照合済み。NeuralNote CLI の Voice、143 BPM、CPU で一時フォルダに MIDI を生成し、Bitwig と同じ読取器でノート数・長さを照合する。
- 除外区間は境界で分割された箇所も元の音声を参照。A2 以前のオーディオに変更なし。
- 9パート全ての採譜完了。MIDI 読み戻しでノート数と区間内の長さを確認。
- B2 を上段 Grand Piano の 204 拍に挿入。58 ノート。
- C2 を上段 Grand Piano の 224 拍に挿入。69 ノート。
- D1 を上段 Grand Piano の 264 拍に挿入。96 ノート。
- E1 を上段 Grand Piano の 296 拍に挿入。39 ノート。
- F1 を上段 Grand Piano の 312 拍に挿入。169 ノート。
- G1 を上段 Grand Piano の 348 拍に挿入。76 ノート。
- H1 を上段 Grand Piano の 380 拍に挿入。53 ノート。
- C3 を上段 Grand Piano の 416 拍に挿入。71 ノート。
- アウトロ を上段 Grand Piano の 456 拍に挿入。69 ノート。
- 独立した読み戻しで9パートの名前、開始拍、ノート数と既存MIDIを照合。
- 配置と独立照合済み。初回の project_save は受理されたが元ファイルの更新を確認できず、再確認する。
- 状態：完了。上段 Grand Piano の9クリップ計700ノートを独立照合。MCP の保存要求では更新が見えず、Bitwig の Cmd+S で元 .bwproject を保存し、21:40:38 の更新と保存ログを確認。

### 完了済み進捗のアーカイブ

- 状態：完了。両方の PROGRESS.md から完了済み項目を移し、残作業のある項目を現行ファイルに残した。

### テキストクリッピングの整理

- 状態：完了。検証用の一時フォルダのパスだけを含む指定の .textClipping を削除。参照がないことと削除後の不在を確認。

### ツール別の作業指示の分割

- 状態：完了。5ツールの指示を .agents/ に分割し、ルートと既存のツール内 AGENTS.md から辿れることを確認。

### Bitwig MCP README の日本語化

- 状態：完了。現行35ツール、ボーカル採譜の流れ、導入と動作上の制約を日本語で記載。登録ソース、ツール名、ローカルリンク、git diff --check で照合。

### ボーカル採譜手順の記録

- 状態：完了。検証済みの MCP／NeuralNote CLI の手順を .agents/vocal-to-midi.md に保存し、両ツールの指示から参照できるようにした。


### Bitwig MCP のオーディオ素材配置・編集

- 目的と完了条件：アレンジャーの素材配置、フェード／クロスフェード、イベントゲイン、ストレッチ操作を実装し、ビルドと可能な実機検証を行う。
- 次の手順：既存の内部APIアダプターとインストール済みBitwigのクラスを照合する。
- 確認：インストール済み Bitwig から素材参照、イベント作成、フェード、ゲイン、WarpMode のメソッドとネイティブの隣接フェード処理を確認。JDK 21 を一時領域に取得。通常 Gradle はキャッシュ用ロックを作成できなかったため、既存拡張とアプリの JAR を使う差分コンパイルも行う。
- 4ツールのソースと音声一覧の拡張を実装。Java 21 の差分コンパイルと拡張パッケージ化に成功。Bitwig を起動していないことを確認したので、元曲のコピーと合成 WAV で実機検証する。
- 実機の空プロジェクトで配置・重複拒否・フェード・ゲイン API 応答・WarpMode 読み戻しを確認。分割が自動で短いクロスフェードを作るため既存のフェードを変更できるよう修正し、再ビルド済み。
- 最終ビルドを Extensions に導入し、同梱成果物と SHA-256 が一致。旧版は `/tmp/bitwig-audio-installed-backup.bwextension` に保存。通常の Gradle テストは未実施。Java 21 の差分コンパイルと git diff --check は成功。
- 状態：実装・配布完了。実機の最終確認は保留。新規検証プロジェクトを一時フォルダに保存した。再起動時に元曲の未保存変更についてダイアログが出たため、保存・破棄は行わず再起動を中断した。
- 再開：ユーザーが元曲の未保存変更を処理してから Bitwig を再起動し、`/tmp/bitwig-audio-fixture/New 1.bwprojectMCP-Audio-Fixture/New 1.bwprojectMCP-Audio-Fixture.bwproject` を開く。スナップショットで対象を確認し、`arrangement_crossfade_audio_clips` に track_index 2、start_beat 20、duration_beats 0.25 を指定し、22拍で始まる右側のフェードインを読み戻す。ゲイン値の独立検証も行う。
- 再開：ユーザーの再起動後、稼働中の登録、クロスフェードの読み戻し、ゲインの比較を確認する。
- 再起動後に全39ツールの登録を確認。クロスフェードの実行時に内部メソッドへの編集コンテキスト引数が欠けていたため追加し、再ビルドした。
- 最終版の引数修正を Extensions に導入。終了時に元曲の保存確認が出たため、未保存変更の扱いをユーザーに確認中。保存・破棄の操作は保留。
- 完了：修正版を再起動後に読み込み、検証専用プロジェクトでクロスフェード 0.25 拍を独立読み戻し。イベントゲインは 0 dB／−6 dB に設定した合成 WAV のバウンス後の RMS 差 −6.000 dB を実測。元曲の未保存変更はユーザーの指定に従って破棄し、実機編集は検証プロジェクト内でのみ実施。


### Bitwig MCP のアレンジャー MIDI ノート編集

- 目的と完了条件：既存クリップへのノート追加・削除・変更、範囲内のクオンタイズと移調を実装し、合成素材で検証する。
- 次の手順：既存の読み取りが返すクリップ番号・ノート情報と Bitwig 内部のノート編集 API を照合する。
- 実装：3つの個別操作と範囲指定のクオンタイズ・移調を `arrangement_edit_midi_notes` に追加。ノート一覧に編集対象の番号・チャンネル・ベロシティを追加。Java 21 の差分ビルドを確認し、合成プロジェクトでの動作確認へ進む。
- 前の拡張をバックアップし、MIDI 編集版を導入。検証用の2ノートの SMF と、各操作・拒否・Undo/Redo の読み戻し手順を一時領域に作成。
- 実機：40ツール登録。初回変更で通常ノート用の削除メソッドが必要と判明したため修正・再導入。合成 SMF の追加・移動と長さ／キー／チャンネル／ベロシティ変更、クオンタイズ、移調、削除、同一ピッチ重複拒否、音域超過拒否、Undo／Redo を各呼び出し後に読み戻して確認した。
- 完了：ベロシティのみの変更、全ノート削除後の空クリップ保持、Undo による元ノート一覧の完全復元も確認。拡張成果物と導入済みファイルの SHA-256 が一致し、git diff --check 成功。検証はテスト専用プロジェクトで実施。Gradle のフルテストは未実施。


### Bitwig MCP の未実装機能の調査

- 目的と完了条件：稼働中のツール一覧とソースを照合し、標準的な制作操作の未実装・部分対応を報告する。
- 次の手順：MCP のツール一覧と登録ソースを読む。
- 検証：localhost:61169 への接続は失敗。登録ソースの35件とインストール済み拡張の登録クラス参照、各ツールの引数を照合した。
- 状態：調査完了。主な未実装は録音、再生位置・ループ操作、汎用クリップ編集、オーディオ素材挿入、ミックス・ルーティング、オートメーションポイント編集、マスター／ステム書き出し。
- 楽曲の AGENTS.md にオフライン時の照合手順を追記。完了記録の移動先 `.agents/old/progress.md` は読み取り専用のため、この記録をここに保持する。

### Bitwig MCP README の API 一覧

- 目的と完了条件：ローカルの実装済みツール全件と、標準的な制作操作の未実装範囲を README に記載し、ツール名を稼働中の一覧と照合する。
- 次の手順：MCP の全ツール名と登録ソースを照合し、README の既存一覧を補完する。
- 状態：完了。Bitwig MCP の README の「実装済み API」を全40ツールに更新し、主要な未実装操作を11工程に分けて追記。アレンジャー MIDI の引数説明を一覧から参照できる位置に移動した。稼働中の tools/list との名前・件数の完全一致と git diff --check を確認。


### Sampler Slice の MCP 対応可否調査

- 目的と完了条件：Bitwig 6.1 公式仕様、ローカル実装と同梱 Java API を照合し、実装可能な範囲と未検証項目を報告する。
- 状態：調査完了。Bitwig 6.1 正式リリースノートとローカル 6.2 Beta 3 JAR を確認。内部の手動スライス追加・移動・削除、方式変更とクリップ変換を確認した。MCP への実装と実機での呼び出しは未実施。


### Bitwig MCP の Sliced Sampler 編集

- 目的と完了条件：Sliced Sampler の一覧取得、手動スライスの追加・移動・削除、分割方式の設定を実装し、検証用プロジェクトで結果と Undo を読み戻す。
- 次の手順：Sliced Sampler の内部モデルと Undo 付きのネイティブ操作を照合する。
- 実装：`sampler_get_slices` と `sampler_edit_slices` を追加し、Java 21 で差分ビルド成功。Bitwig 内蔵 Sampler の SAMPLE コンポーネントからモデルを特定し、ネイティブの履歴付き編集操作を使用する。次に合成 WAV で検証する。
- 検証用 Sampler を生成し、合成 WAV が等分8個、0.25秒ごとの開始位置で読めることを確認した。解析時間を参照する取得方法では素材長が0になるケースがあったため、元ファイルのメタデータ尺に切り替えた。
- 完了：製品版のみを Extensions に導入し再起動。合成2秒 WAV の8等分、5方式への切り替え、手動マーカーの追加・移動・削除、自動と手動の混在、範囲外・重複・自動マーカー削除の拒否を確認。各書き込み後に Undo し、モード・位置と一覧の復元を読み戻した。全42ツールの登録を確認し、READMEに追記。元曲へのテスト編集なし。Gradle の全テストおよび Bitwig 6.1 実機は未確認。


### アレンジャー MIDI の公開API制約を README に記載

- 目的と完了条件：MIDI CC、ピッチベンド、ノートエクスプレッションの未実装理由を公開 Controller API と照合し、確認できた範囲だけ README に記載する。
- 完了：6.2 Beta 3 同梱の ControllerHost、Clip、NoteStep、NoteInput と内部プロジェクトの Clip／NoteExpression を照合。生 MIDI CC／ピッチベンドとエクスプレッションカーブの直接編集は公開APIに該当操作なし、ノート単位の値は公開設定に対応するが MCP 側が未対応、と README で区別した。git diff --check 成功。


### Bitwig MCP README の対応バージョン

- 目的と完了条件：このローカル版の動作確認済み Bitwig Studio バージョンと互換性の確認範囲を README 冒頭に明記する。
- 確認：インストール済みアプリの Info.plist と既存の実機検証記録はいずれも Bitwig Studio 6.2 Beta 3 を示す。
- 完了：README 冒頭に対応バージョン節を追加。6.2 Beta 3（macOS）で確認済みとし、6.1・他版・他OSを未検証と明記。既存の内部APIとPNGの注意を同じ節へ移動。git diff --check 成功。

### Bitwig MCP の基本ワークフロー拡張

- 完了：ウォークフローを実装し、実機のツール55件とREADMEを照合。検証用プロジェクトでプロジェクト操作、拍・小節・キュー移動、キューと履歴、クリップ編集、オーディオイベントの分割と両端トリム、ストレッチマーカー、式カーブ、トラックグループ化、音量・パンと Sampler のオートメーション、MIDI と WAV の書き出しを確認。
- 再開後：track_control の move を同一親のメイントラックのネイティブ並べ替えに変更し、JDK 21 と SDK 19 でコンパイル。Bitwig 6.2 Beta 3 の空の検証用プロジェクトで固有名を付けた2トラックを前後両方向に移動し、いずれも順序と Undo の復元を読み戻した。修正版の拡張を導入済み。既存 Gradle テスト11件は前回のビルドで成功。残りの項目は作業中の PROGRESS.md を参照。

### Bitwig MCP の離散オートメーション

- 完了：arrangement_track_automation にトラックミュートと離散デバイスパラメーターの解決経路を追加し、README を更新。Bitwig 6.2 Beta 3 の検証用コピーでミュートの追加・取得・移動・削除と Undo を確認。公開 SDK 19 と JDK 21 で差分コンパイル成功。外部プラグインと内蔵デバイスの実機確認は現在の PROGRESS.md に記録。

### Bitwig MCP のグループ間トラック移動

- 完了：track_control の move が別グループへの before／after と、グループ内末尾への inside を扱う。Bitwig 6.2 Beta 3 の検証用コピーで before／inside の移動、Undo、循環拒否を確認。JDK 21／SDK 19 で差分コンパイルし、修正版を導入。README を更新。

### project_snapshot のグローバルスケール取得

- 完了：Bitwig 6.2 で追加された公開 Controller API 26 の Transport.rootKey() と scale() を使用。project_snapshot.global_scale に root_note と scale_type を追加。SDK 26 に変更して差分コンパイルし、Bitwig Studio 6.2 Beta 3 の検証用プロジェクトで C / Major を読み戻した。修正版を導入し、README に最低 API バージョンと返却形式を記載。

### グローバルスケールの設定

- 完了：transport_set_global_scale を追加。アクティブプロジェクトの名前を照合し、公開 Controller API 26 の離散選択肢で両項目を検証した後に指定された値を設定。Bitwig Studio 6.2 Beta 3 の検証用コピーで同時変更・個別変更、無効値の際に既存値が維持されること、および元の設定への復元を読み戻し確認。ビルド・導入し、README のツール一覧と使い方を更新。

### Bitwig MCP のベンダー名変更

- 完了：getHardwareVendor() を syun77 に変更し、README の設定手順を更新。既存の拡張をバックアップして修正版を配置し、インストール済みクラスの戻り値を javap で確認。コントローラー設定と再起動はユーザーが行う。

### MCP サーバー起動通知

- 完了：JettyServerManager の起動成功メッセージからバージョンを削除し、接続先 URL を保持。差分コンパイルして拡張を配置し、インストール済みクラスの文字列を確認。起動中の Bitwig での通知表示は未確認。

### クリップエイリアス

- 完了：arrangement_manage_clip に alias／make_unique を追加。launcher_clip_alias で同じトラックの空スロットに共有パターンを配置し、クリップを独立化できる。実機の tools/list は58件。6.2 Beta 3 の検証用コピーで MIDI パターン共有、独立化、複製の独立性、Undo、および Launcher の共有パターン確認、Make Unique 呼び出し、Undo を確認。拡張を導入し README を更新。オートメーションクリップ、画面間の作成、重複パターンの統合は未対応。

### クリップ属性編集

- 完了：既存のループ操作に加え、clip_attributes でアレンジャーと Launcher の名前、色、ミュート、再生開始オフセット、ループ開始・長さ・有効状態、クオンタイズ基準を取得・編集できるようにした。SDK 26 でビルドし導入。6.2 Beta 3 の検証用コピーで両方の全属性変更、読み戻し、Undo を確認。色は Bitwig のパレットへ丸められる。README 更新。

## オートメーションクリップ API（完了）
- `arrangement_automation_clip` を登録。Arranger の音量・パンの一覧、作成、パターン内のポイント一括差し替え、削除に対応。README に入力と制約を記載。
- SDK 26 で変更クラスをコンパイルし、拡張を更新。Bitwig 6.2 Beta 3 の MCP-Discrete-Fixture で全60ツールの公開、0拍からの音量クリップ作成、パンの編集と読み戻し、クリップ重複・既存ポイントの上書き拒否、各編集の Undo を確認。

## 外部デバイス操作 API（完了）
- `plugin_parameters` で外部プラグインのパラメーター一覧・個別取得・値設定を追加。同じネイティブのパスで `arrangement_track_automation` のポイント編集に対応。`track_send_midi` でトラックの既存経路にライブ MIDI 送信を追加。SDK 26 で差分ビルドし拡張を導入。
- Bitwig 6.2 Beta 3 で全62ツールを確認。検証用コピーで Mix の設定と読み戻し、ポイント追加・移動・削除と各 Undo を確認。Mix の直接設定は Undo 履歴に入らなかったため値を明示復元した。MIDI の送信要求成功、プロジェクト名不一致、システムメッセージと不正なデータ長の拒否を確認。物理機器での受信は未検証。

## Utility デバイスとモジュレーション API（完了）
- `utility_device`、`device_modulators`、`arrangement_device_modulators` を追加。公開 SDK 26 の Tuner 出力・モジュレーター挿入・出力一覧を使用。モジュレーター本体の列挙と削除はネイティブモデルを使用。
- Bitwig 6.2 Beta 3 の検証用コピーで全65ツール、Tool／Tuner・LFO／Segments の挿入、LFO のライブ出力、Segments の MSEG 一覧、個体削除・Undo・不正対象の拒否、440 Hz 合成音の検出（440.087 Hz）、無信号応答を確認。試験クリップとデバイスは Undo で取り除いた。

## Drum Machine API（完了）
- Bitwig 標準 Drum Machine の `drum_machine` を追加。トラック末尾への挿入、MIDIノート単位の一覧、空パッドへのサンプル／内蔵デバイスの挿入、名前・ミュート・ソロ・有効化・音量・パンに対応。SDK 26 で差分ビルドし最終拡張を導入。
- Bitwig 6.2 Beta 3 の MCP-Drum-Verify で全66ツール、ノート36のSampler、ノート0・127のPolymer、全設定の読み戻し、空パッド・既存パッドの上書き・プロジェクト名不一致の拒否、各挿入・パッド名変更の Undo を確認。公開パッド削除が反映されなかったため内部経路を試したが、試験時にオーディオエンジンが異常終了した。削除は最終実装から除外し、再起動後に残りの操作を再検証した。

## Bitwig 6.0／6.1／6.2 の追加機能（完了）
- 6.0のアレンジャーオートメーションクリップに同じレーンの alias と make_unique、レスポンス内の content_ref を追加。共有点の編集、独立化、Undoを確認。
- 6.1のSamplerワークフロー向けに utility_device からのSampler挿入を追加。既存のSliced Sampler編集とTunerは対応済み。
- 6.2のController API 26 を使い、device_manage の素材ステータス・読み込み、launcher_clip_manage のグリッド指定クオンタイズ・内容倍化・ノート消去、launcher_playback の状態確認・アレンジャーへの復帰を追加。
- Bitwig Studio 6.2 Beta 3 の検証用コピーで合成WAV読み込みと素材名、0.25拍のノートを1拍グリッドの0拍へ移動、倍化後の0拍／4拍、ノート消去、各Undo、Launcherからアレンジャーへの復帰を確認。SDK 26で差分ビルドし最終拡張を導入。対応範囲と残る機能はREADMEを参照。

## Bitwig 6.2 ステム分離・ARA・Event Modulators・Launcher進捗（完了）
- `launcher_playback.status` にトラック単位の `clip_progress` と `loop_count` を追加。Controller API 26 のベータ機能を拡張定義で有効化した。
- `launcher_note_event_modulation` を追加。公開 `NoteStep` を用いて同じトラックの音量・パン・デバイスリモートへの変調量を読み書きする。ステム分離と ARA 編集用の公開メソッドは確認できず、既存の関連APIとの差をREADMEに記載した。
- Bitwig Studio 6.2 Beta 3 の MCP-Discrete-Fixture で68ツール、クリップの進捗変化・2周目での周回数1・アレンジャー復帰でのリセットを確認。パン−0.42、音量0.30、Tool の Pan リモート0.45の読み戻し、音量・デバイスリモート編集のUndoを確認。検証用のノート・クリップ・デバイスはUndoで取り除いた。SDK 26 の差分ビルドを導入済み。

## WeModulate版との機能比較（完了）
- WeModulate/bitwig-mcp-server main の公開コードと現行Java拡張を照合。候補はブラウザーの絞り込み／プリセット操作、用途ベースのデバイス検索・推薦、ネストしたチェーンの汎用ナビゲーション、外部プラグインウィンドウの開閉、MCP Resources／Prompts。
- 基本再生、ミキサー、パラメーター、プロジェクト情報は現行ツールで対応済み。公開コードの比較のみで、ソース移植・実機操作は行っていない。

## ブラウザー・ネストチェーン（完了）
- PopupBrowser の `browser_search` に検索文字列・カテゴリ・作者・タグと選択肢を追加。`device_manage.replace_preset` を既存デバイスの .bwpreset 差し替えに対応させ、`device_chain_list` で Bitwig 標準コンテナを再帰取得できるようにした。
- 6.2 Beta 3 で70ツール、カテゴリ／作者／タグ、複合フィルター、無効フィルター後の再検索、Tool から Sampler／Instrument Layer への差し替えと Undo、Instrument Layer の2レイヤー、Drum Machine のノート36配下のSamplerとパスを確認。SDK 26 で差分ビルドして拡張を導入。READMEへ使い方と制約を追記。
## Sampler の検出ピッチ取得可否

- 目的と完了条件。Bitwig の解析ピッチが現行 MCP または Controller API から取得できるかを確認し、代替手段を回答する。
- 完了。Bitwig 6.1 公式リリースノート、同梱 Controller API リファレンス、SamplerSliceTool と UtilityDeviceTool を照合。現行 MCP に Sampler の解析曲線の取得はなく、Controller API にも直接取得するメソッドは確認できない。Grid Sampler の Pitch Out は再生位置の解析値を出力する。Tuner の read_tuner は再生音を測る。

## Sampler と Tuner のピッチ取得（完了）

- `sampler_get_average_pitch` を追加し、Sampler 内部解析の素材全体平均と無音判定を取得できるようにした。Tuner は既存の `utility_device/read_tuner` を使用。README に指定例を追記。
- Bitwig 6.2 Beta 3 に拡張を導入。PitchCheck の 440 Hz 合成音で Single Sampler の 440.179 Hz／MIDI 69、Tuner の 440.087 Hz、双方の無信号応答を確認。Sliced 形式とネスト時の平均ピッチは実機未確認。
- Gradle のリリース用 Nyx がサブディレクトリを Git リポジトリとして認識できなかったため、一時コピーでリリース設定を除いて test bwextension を実行。11 テスト合格、git diff --check 成功。

## ブラウザーパネル検索（完了）

- `browser_panel_search` を公開 Controller API 26 に実装。右側パネルを開き、ソースと検索語を指定して Bitwig の結果名・件数を取得。README に日本語 UI の例を追加。
- Bitwig 6.2 Beta 3 の PitchCheck で `kick` 1337 件、`kick psy` 133 件、`kick 909` 51 件を確認。`kick 909` はパネル表示と MCP の先頭6件が同じ順。0件、未知ソースの拒否、表示中の候補確認も実施した。
- リリース設定を除いた一時コピーで Gradle test bwextension 成功（11 件）。拡張を導入し再起動済み。git diff --check 成功。

## ブラウザーパネルの公開検索 API（完了）

- browser_panel_search に filters と filter_options を追加。公開 API 26 で表示中のセクション名・候補名・ヒット件数・選択状態を読み取り、条件を複数指定できる。README を更新。
- PitchCheck と Bitwig 6.2 Beta 3 の日本語 UI で、kick 909 + キック + rhythmic が1件、全解除で51件、無効なセクションを拒否、プリセットの bass が550件で作成者・デバイスの選択肢を返すことを確認。
- 個別ワイルドカードによる解除では結果が残るため採用せず、公開の全解除操作と再指定を使用。ビルド、テスト、差し替え、再起動、git diff --check 完了。

## サンプル検索インデックス（完了）

- 単一 SQLite と FTS5 による登録・検索、複数ルート間の重複防止、差分処理、WAV 自動タグを実装。Bitwig 6.2 Beta 3 の設定済みサウンドコンテンツロケーションの読み取りと、Sampler の絶対パスによる平均ピッチの取り込みを追加。README に使い方を記載。
- PitchCheck で合成 WAV 4件を登録。再登録で変更0件、1件の更新で更新1件。「短い 909 キック」で短いキックが1位、理由と絶対パスを確認。Bitwig が検出した MIDI ノート69のタグで該当素材を検索できた。実設定のロケーションが1件取得できることを確認。既存サウンドライブラリの一括取り込みは未実行。
- Gradle の一時コピーでテスト13件成功。拡張を差し替えて起動し、git diff --check 成功。

## 実サンプルライブラリの一括登録（完了）

- Bitwig の設定済み Sound Content Location 1件を `sample_index_register {}` で登録。新規6024件、WAV解析5953件、メタデータのみ71件。SQLiteのルート別件数と照合済み。
- 実素材で「明るい 短い スネア」「暗い 短い キック」の上位3件ずつの解析タグ・順位・実在パスを確認。「短い 909 キック」では 909 に一致しない候補も上位に入り、型番の必須指定に未対応と確認。

## サンプル検索の型番必須指定（完了）

- sample_index_search に required_terms を追加し、ファイル名・フォルダ名に完全トークン／連続語句の AND を適用。理由に一致箇所を付け、README に使い方を追記。
- Bitwig MCP で「短い 909 キック」＋必須909を実行。設定済み Sounds は0件。インストール済み Legend 909 パック161件を追加登録し、Kick Legend 909 01、02、03 の順で絶対パスの実在と必須型番・自動タグの理由を確認。
- テスト14件成功。拡張導入・再起動と git diff --check 完了。

## 外部プラグインのプリセット一括保存
- 完了：`plugin_preset_export` を登録し、指定フォルダ配下の .fxp／.vstpreset／.h2p を Bitwig のネイティブ保存処理で .bwpreset に変換できるようにした。開始、進捗取得、停止に対応し、既存出力をスキップする。変換対象は Bitwig が対応プラグインを解決できるファイル。独自 UI 内のプリセット、CLAP 一覧、.fxb の展開は対象外。
- 検証：リリース用 Nyx を外した一時ビルドでテスト14件と拡張ビルドが成功。導入済み拡張を更新し、実機 tools/list に登録を確認。OTT の VST2 2件と VST3 1件を保存して再読み込みした。VST2 の Depth は23%と77%を保持した。混在フォルダで成功3件と破損・非対応2件を報告し、再実行時に成功済み3件をスキップした。使用中トラックを拒否し、処理後の空チェーンを確認。対応 VST のある .h2p の成功例は未検証。
- 前回の可否調査では、当時の登録に検索・適用が存在し新規保存が未実装であることを確認した。前回は通常サンドボックスから localhost に接続できず、今回はサンドボックス外で稼働中のツールを確認した。

## Spire のプリセット一覧
- 完了：Spire の workspace.db を読み取り専用で照会し、Factory Sounds 1079件と User Library 448件を曲プロジェクトの `Spire プリセット一覧.csv` に出力。ユーザー分のファイル存在と CSV 全1527行のデータを照合。稼働中の MCP の instrument_search では Spire 名の一致0件。変換や一括保存は未実施。

## Spire プリセット一覧の MCP 対応
- 完了：読み取り専用の `spire_preset_list` を追加・導入。名前とフォルダの部分一致、Factory／User、limit／offset で絞り込める。README に使用方法を記載した。
- 実機確認：稼働中の tools/list、全1527件（Factory 1079、User 448）、Factory の Leads と lD の複合条件195件、User の nhato 条件128件、範囲外ページ、絞り込みのリテラル一致、無効引数の拒否を読み取り専用 SQLite 照会と照合。DB は検証前後で SHA-256 が一致。既存 Gradle テスト14件成功。

## Spire の VST3 から CLAP への移行方法
- 完了：ローカルの VST3 1.5.19、CLAP 1.5.22、Spire フォルダの .bwpreset 50件を確認。CLAP 版の状態変換ファクトリーの公開を確認し、Bitwig のメーカー対応時のネイティブ変換を公式資料で確認した。ユーザープリセットの変換・書き換えと再読み込みは未実施。

## Spire VST3 → CLAP の条件付き実機検証
- 判定完了：既存 LD_Cherry Blossom.bwpreset のコピーを Bitwig 6.2 Beta 3 に読み込み、VST3 1.5.19 の ID に対するネイティブ CLAP 変換候補がないことを確認。CLAP 1.5.22 は未知の ID にも同じプラグインファクトリーを返したため、前回の状態変換対応判定を訂正。CLAP 変換・再読み込みの成功条件を満たさず、一括保存は追加しなかった。
- 元の50件は SHA-256 ですべて一致。検証ビルドを元の拡張に戻し、検証トラックのデバイスを削除した。

## Nhato Spire Essentials の CLAP プリセット化
- 完了：128件を Bitwig ライブラリの `Presets/Spire/CLAP/Nhato Spire Essentials` へ新規配置。各ファイルに作成者 Nhato、カテゴリー、タグ、個別の日本語説明を設定。
- 検証：ネイティブ Bitwig 保存後に全128件のメタデータと埋め込み状態を読み戻し、CLAP 1.5.22 の状態読み込み・再保存で全件一致。Bitwig で ARP 8BIT、BS DARK REESE、LD CHERRY BLOSSOM を再読み込みし、各 .spf2 の722項目が一致。元の .spf2 128件と既存 VST3 .bwpreset 50件のハッシュを照合。作業用拡張を元へ復元した。


## Nhato Spire Essentials 128件の実音分析と説明文更新（完了）

- Bitwig 6.2 Beta 3 / Spire CLAP 1.5.22 の専用プロジェクトで試聴 MIDI を使い、全128件を Bitwig MCP からロード。各音色のロード後に元の722パラメーターを照合してから `arrangement_export_audio` のステムで書き出した。
- ステムのクリップはトラック音量レーンに固定 Hold ポイントを作成して解消。全128件の WAV を `Nhato Spire Essentials WAV` に配置し、24-bit PCM／44.1 kHz／ステレオ、約6.86秒、ピーク −31.10〜−11.84 dBFS を確認。
- 全 WAV から発音と立ち上がり、帯域分布、左右差、ノートオフ後の余韻を測定。余韻が測定窓の末尾まで残った12件は約3.4秒までの実測として記述した。
- Bitwig のネイティブ保存処理で CLAP 版128件の日本語説明を更新。全件で作成者 Nhato、カテゴリー、タグと埋め込み CLAP 状態の一致を読み戻し。元 .spf2 と VST3 版50件をハッシュ照合。通常版 MCP を復元し、ARP 8BIT／BS DARK REESE／LD CHERRY BLOSSOM を再読み込みして元の722パラメーター一致を確認。

## Nhato プリセットのブラウザー重複調査（完了）
- 実ファイルは128件で、My Library の CLAP プリセット索引内に各ファイル名が2回出現。選択されていた ARP ACID BP 1 の表示説明は更新後の文と一致。ファイルと索引は読み取りのみで照合した。

## プリセット試験出力・差分レンダー・測定（完了）

- `preset_audition` の start/status/cancel、ネイティブプリセット挿入・ステム出力、ピークと形式の試験検証、WAV 照合、測定 JSON を実装。試聴と外部プリセット一括保存で検証用トラックの排他を共有。
- Bitwig 6.2 Beta 3 で試験3件と後続1件、厳しいピーク条件で最初の試験が失敗したとき後続0件を確認。Nhato 既存128件の WAV を取り込んで測定を保存。変更なしでは128件再利用、コピー1件変更時は127件再利用＋1件だけ再レンダー、さらに再実行すると全件再利用。元ライブラリのプリセットと WAV は変更せず照合。
- 一時 Gradle ビルド（上流の Nyx リリース設定を除外）でテスト16件成功。最終拡張を導入し、登録された MCP ツールで試験出力と差分を再確認。

## プリセットの説明だけを更新（完了）
- ARP 8BIT の既存重複をこの1件だけ再索引して解消し、保存済み測定値の立ち上がり0.12秒、中低域約55%、余韻0.44秒を説明欄へ反映。再起動後の通常検索1件、タグ3件、Favorites 1件を確認し、試験用の星印を外して初期状態に戻した。
- `preset_description_update` を実装・導入。検証コピー2件のプレビューと一括更新、再実行時の unchanged、期待した説明と異なる1件の拒否、inode とシリアライズ済み音色データの一致を確認。Gradle test/bwextension 成功。実ライブラリで変更されたファイルは測定キャッシュのSHAと比較して ARP 8BIT のみ。

## Nhato 残り127件の説明更新と重複解消（完了）
- 保存済み測定 JSON と WAV を照合し、MCP の `preset_description_update` で127件が preview ready、apply updated。ARP 8BIT の先行適用を含む全128件の説明と、更新前後の音色本体・タグ・作成者・カテゴリーを検証。
- 既存ディレクトリを索引範囲外へ一時退避し、旧表示が消えてから元のパスへ戻した。実ブラウザー255→128行。分類ごとの検索で全128名が各1回と確認。Favorites コレクションをバイト照合（対象フォルダーの登録は当初0件）。

## Spire お気に入り同期の可否（完了）
- 読み取り専用で Spire の `vst_preset.is_favorite` と Nhato のお気に入り25件、対応 Bitwig プリセットを照合。MCP に同期機能なし。

## Spire お気に入りを Bitwig に追加（完了）
- `spire_favorite_sync` をビルド・導入。Nhato 25件がプレビューで一意に照合できた。部分フォルダーでは24件不足し apply が0件。実フォルダーに25件追加し、再実行は25件 already_favorite／追加0件。
- Bitwig ブラウザー Favorites を Nhato フォルダーで絞り、25名を照合。保存済み Favorites の既存491項目を全レコード比較し、Spire DB と対象128プリセットのハッシュ一致を確認。

## プリセット試聴で説明変更をキャッシュ再利用（完了）
- 対応する Bitwig コンテナのシリアライズ済みデバイス・埋め込みリソースを差分判定に使用。ヘッダーを解釈できない場合は全体ハッシュで照合する。旧形式は全体ハッシュか、同ハッシュに一致するバックアップと音色データの一致で移行。
- Nhato 旧キャッシュ128件を再レンダー0件、WAV のパス・照合値・測定値の一致で移行。その後のバックアップ指定なしの再実行も128件再利用。実機で検証用2件をレンダー後、説明のみの変更は0件、実際の音色変更は1件のみレンダー。
- Gradle のテスト18件成功。ローカルに最終版を導入。

## Spire の Bitwig MCP 操作指示（完了）
- `.agents/bitwig-mcp-spire.md` に一覧取得、形式の制約、試聴・測定キャッシュ、説明更新、重複の照合、Favorites 同期の実機手順をまとめ、`.agents/bitwig-mcp.md` からリンクした。相対リンクと README のツール名を照合し、git diff --check に成功。

## VPS Avenger ARP の MIDI クリップ化（完了）

- Avenger 2.5.3 VST3 の ARP 画面右上のプリセットメニューから通常と三連を書き出した。実ファイルは120 PPQ、各10ノートで End of Track は最終ノート終端。16ステップの末尾4ステップの休符はファイルに含まれず、3拍／2拍だった。
- MCP の arrangement_import_midi_notes に clip_length_beats を追加し、検証用プロジェクトで4拍／8/3拍、ノート位置・ベロシティ、短い長さと重複の拒否、Undo／Redo、保存を確認した。Gradle の18テスト成功、拡張は導入済み。検証プロジェクトと両SMFは曲の作業フォルダの Avenger ARP Verification に保存。

## Avenger の MCP 操作範囲（完了）

- Avenger 2.5.3 VST3 の公開パラメーター2561件を実機で読み取り、ARP／DrumSQ のパターン切替と制御の候補を特定。設定変更と再生反映、離散値の対応は未検証。

## Avenger ARP／DrumSQ の MCP オートメーション測定（完了）

- GUI を使用せず、検証コピーの ARP1 Pattern Index と DrumSQ Pattern に Hold で0、4、8、12拍の点を追加した。両方の再生中の値が0、1/3、2/3、1へ変化し、各指定拍直後0.113拍以内の読み戻しで新しい値を確認。作業フォルダーに Avenger Pattern MCP Verification.bwproject を保存。ラベルと発音を照合する残作業は曲の PROGRESS.md を参照。

## Avenger パターン比較 WAV（レンダーと測定完了）

- MCP だけで検証コピーに143 BPM、C minor、ARP／DrumSQ 各4候補を4小節ずつ配置。プロジェクトと53.706秒／44.1 kHz／24 bitのWAVを曲の Avenger Pattern Comparison に保存。
- ARP 部は３音同時の和音で無効・短ゲートの対照と同じ傾向。ドラム単独は全区間デジタル無音で、連結WAVの残響は直前のARP部由来。異なる実フレーズを持つ Avenger プリセットを読み込める状態で再検証が必要。

## Avenger 用パート操作コマンド（完了）

- bitwig-mcp/tools/avenger.py を追加し、既存のローカル MCP だけで status、solo、mute、enable、disable、restore を実行できるようにした。パートの指定と復元手順は bitwig-mcp/tools/AVENGER.md に記録し、リポジトリの AGENTS.md から参照する。
- 検証用コピーで OSC／Drum のソロ、OSC ミュート、ARP1 無効化／有効化、DrumSQ 有効化／復元、元音量への復元とプロジェクト名不一致の拒否を設定値の読み戻しで確認。

## Avenger ワンショットの CLI 実装（完了）

- bitwig-mcp/tools/avenger.py の render-hit で、指定した MIDI ノートの挿入、OSC／DrumSQ の停止、MCP WAV レンダー、ピーク判定、一時クリップ削除と設定の復元を接続。AVENGER.md に使い方を追加。
- 実機でチャンネル1のノート全域が無音。ノート36のコマンドで無音拒否・出力なし・仮クリップ削除、合成 PCM で有音とフルスケールを検査。実キックの検証はプロジェクト側 PROGRESS.md を参照。

## Avenger DRM Volume を揃えた単発再試験（完了）

- 追加5件の保存値を MCP で読み戻し、独立コピーで DRM Volume=0.5、DrumSQ Enabled=0、OSC Volume=0 にして単発45件を再測定した。Factory と HardStyle X は C スロットを0.5にした単発18件も試した。全件無音判定、WAV 出力なし。0.5 と表示上の厳密な0 dBの対応は未確認。

## HardStyle X の DrumSQ 無効・有効の単発比較（完了）

- 検証コピーで OSC=0、DRM Volume=0.5、DrumSQ Enabled=0／1 を読み戻して、MIDI 36／38／48／60 を各1ノートずつレンダー。無効では全 PCM サンプルが0。有効では36／38／48が発音し60は無音。仮クリップを削除、無効条件で音が得られず成果物なし。

## 89小節目の Avenger BD ワンショット（完了）

- 89.2 の MIDI 0、チャンネル1、velocity 110 を照合。HardStyle X のコピーで DrumSQ=0、OSC=0、DRM Volume=0.5、DRM C Volume=0.5、ほかの11スロット=0 でワンショット WAV を書き出した。MIDI 12 の出力も同一 PCM。成果物は曲の Avenger Drum One-shot/HardStyle X BD MIDI 0.wav。

## HardStyle X 全ドラムスロットのワンショット検証（完了）

- HardStyle X の各スロット VOL を0.5、ほかを0、DRM Volume=0.5、OSC=0、DrumSQ=0に設定。チャンネル1の MIDI 0〜11、velocity 110 で12件すべて発音した。44.1 kHz／24 bit ステレオ WAV は曲の Avenger Drum One-shot/HardStyle X VOL 0.5 に保存。区間先頭の残響が見つかった5件を単独で再レンダーし、SN1／PC2／OH は余韻に合わせて延長した。

## HardStyle X の Drum Machine 一括登録（完了）

- bitwig-mcp/tools/drum-kit-import.py を実装。番号付き WAV の事前確認、空き判定、順次ロード、パッド名設定と読み戻しを行う。GUI 操作なしで稼働中の検証コピーの空 Drum Machine に MIDI 0〜11 を登録した。
- 全パッド名、Sampler、実音を確認。12ノートのレンダー打点の波形は対応する原本と一致し、Bitwig が収集した12 WAV は原本とバイト一致。曲の Avenger Drum One-shot/HardStyle X Drum Kit Test に検証プロジェクト・素材・確認 WAV を保存。

## HardStyle X Drum Machine プリセット保存と再利用（完了）

- ロード済みデバイスをサンプル埋め込みの .bwpreset に書く device_preset_save を実装、ビルド・テスト、拡張導入。HardStyle X の内部 ZIP に12 WAVを確認して原本ハッシュと照合。
- 検証コピーの別トラックへプリセットを適用し、MIDI 0〜11、パッド名、Sampler、ミュート等の設定が一致。元と再読み込みの288拍レンダーの PCM は完全一致。プリセットと検証プロジェクトは曲の Avenger Drum One-shot/HardStyle X Drum Machine Preset に保存。
## Sampler パッド素材とプラグイン表示値
- 目的：Drum Machine パッド内素材の読み戻し・差し替え、外部プラグインの表示値・選択肢を MCP に追加。ビルドと実機で照合する。
- 実装中：パッド内の Single Sampler の既存素材モデルを差し替える。plugin_parameters の個別指定で VST の非同期フォーマットを待機し、公開された離散値と任意の読み取り専用表示プローブを返す。
- 拡張のビルド成功、バックアップして導入。稼働中の検証コピーで素材の変更前後・Undo のレンダーと Avenger 表示フォーマットを照合する。
- 完了：修正版を導入。HardStyle X の MIDI 3 で CLP → BD の素材内容、同一チェーン、発音差、Undo で元の PCM に戻ることを確認。Avenger の DRM Volume、ARP1／DrumSQ パターン、DrumSQ Enabled のフォーマットを MCP で確認。Gradle test／bwextension 成功。

## Serum 2 プリセット一覧

- 完了。Serum 2 標準ライブラリを読み取り専用で検索する `serum2_preset_list` を追加。名前・フォルダの部分一致とページングに対応。
- Gradle の既存18テストに合格。拡張をインストールし、Bitwig 再起動後の `tools/list` に登録を確認。稼働 MCP で746件を100件×7ページと46件に分けて取得し、実ファイルの相対パスと完全一致。Factory/Lead の54件も照合済み。

## 外部音源の横断プリセット検索の検討（完了）

- 6音源の検索範囲・試聴・適用と試作条件を bitwig-mcp/tools/PRESET_SEARCH.md に整理し、.agents/bitwig-mcp.md に分類の違いを追記した。
- find と Python の読み取り専用集計で保存版1,066件、音色分類あり1,065件、Pad 109件を確認。初回の一律 Synth はデバイス分類。Python で設計案の相対リンクと JSON を確認。git diff --check 成功。
- 検討の残件・障害なし。実装と実機ロードは対象外。試作時は保存版の読み取りと分類検索から開始する。

## 横断プリセット検索フェーズ1（完了）

- 6音源の .bwpreset を索引化する preset_index と preset_search を実装。PresetMetadata、PresetIndex、PresetSearch、PresetLibraryTool、PresetLibraryToolTest を追加。BitwigPresetDescription と BitwigPresetFile のヘッダー処理を共通化し、McpServerManager に登録。README と tools/PRESET_SEARCH.md に参考仕様の全語一致、バンク、再走査を記載。
- JDK 21 を一時取得。通常設定は Nyx の Git ルート判定で失敗したため local.settings.gradle.kts を追加。./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。合成テスト4件を含む全22件成功。git diff --check 成功。
- 旧拡張を BitwigMCP.bwextension.before-preset-search.backup に保存し、配置後に cmp 一致。初回索引 1,066 件、警告なし。Bitwig を起動し tools/bitwig-mcp.py で list、preset_index refresh（全件再利用）・status、preset_search（パッド109件で先頭4音源、プラック44件、Nhato 内 lead melodic 8件）を確認。プロジェクト編集なし。
- 残件・障害なし。今後は音源固有形式の拡張を検討。コミット・プッシュなし。

## 横断プリセット検索フェーズ2（完了）

- NativeIndex、NativePresets、SpireWorkspace を追加し PresetIndex、PresetSearch、PresetLibraryTool と既存 Serum2PresetTool・SpirePresetTool を更新。保存版の索引と ID を維持し、ネイティブ専用テーブル、形式・ライブラリ指定、分類根拠、内部名検索を追加。README と tools/PRESET_SEARCH.md を更新。
- NativeIndexTest・PresetLibraryToolTest を含め JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension が26件全合格。索引コピーで移行・再走査を確認。git diff --check 成功。
- 旧拡張と旧索引を before-native-search 名でバックアップして配置。通常終了の AppleScript が -128 を返したがプロセス停止を確認後に起動。tools/bitwig-mcp.py で実機登録・全件再利用・既存ツールの件数・Spire DB の前後一致を確認。保存版1,066件、Serum 2 746件、Spire 1,527件、Hive 2,492件、計5,831件。ネイティブのパッド701件、Factory/Lead 54件、Nhato 128件、Hive Pad soft attack 223件。
- 残件・障害なし。ネイティブ音色の読み込みと試聴生成は対象外。コミット・プッシュなし。

## 横断プリセット検索フェーズ3・Sylenth1（完了）

- BitwigPresetAudition、PresetWavMeasurements、PresetPreview、PresetPreviews、PreviewStore、PresetIndex、PresetSearch、PresetLibraryTool、PresetPreviewTool、McpServerManager を追加・更新。検索 ID からの試聴、キャッシュ検証、測定に基づく日本語説明と絞り込みを実装。SylenthBank、NativeIndex、NativePresets 等で Sylenth1 保存版・FXB を追加し README、tools/PRESET_SEARCH.md に記載。
- NativeIndexTest と PresetWavMeasurementsTest を拡張。初回 FXB テストの未作成フォルダー警告を合成環境で修正後、JDK 21 の ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension が30件全合格。git diff --check 成功。
- 拡張・索引を before-preview、before-sylenth1 名でバックアップ。通常終了コマンドは -128 を返したが再起動後の新しい MCP ツール登録と実行を確認。専用プロジェクトをローカル .bitwig-mcp/preview-projects に新規作成し、単音の配置、保存、4音源の書き出し・再利用・空チェーン復帰を確認。測定キャッシュ128件を照合し、再索引で試聴132件を維持。Sylenth1 は保存版567件と17バンクの3,610件。実機の全10,008件再利用、README 検索例11件、4件の WAV 照合と日本語説明一致を確認。
- 実装の残件・障害なし。全件レンダーと音源独自形式の直接ロードは対象外。コミット・プッシュなし。

## 保存済み1,633件のカテゴリ別試聴と測定（完了）

- 専用プロジェクト Category Auditions をローカルに作成。140 BPM、音量0.38固定。33分類と未分類1件を24種類の試聴条件で書き出した。打楽器の範囲確認を含む26クリップのノートを照合した。作業前の索引、再開スクリプト batch.py、確認用 check_batch.py と catalog.py、MIDI、試聴一覧 auditions.html、測定と説明 auditions.json、verification.json は ~/.bitwig-mcp/category-auditions に保存した。音声は ~/.bitwig-mcp/preset-previews に保存し、元プリセットは変更していない。
- BitwigPresetAudition、PresetPreviews、PresetPreviewTool、README に任意の settle_ms を追加。JDK 21、./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功、旧拡張を before-settle.backup に退避して導入。通常終了の AppleScript は -128 を返したが再起動後に実機で登録と動作を確認。Serum 2 のタイムアウトは再試行し、Xpand!2 全件を1秒待機で録り直した。打楽器6件を発音マップに応じて調整。ティンパニ2件は強弱3段階で再試行。末尾到達8件を30拍に延長し、うち2件は60拍で測定完了。
- Bitwig MCP preset_index refresh、preset_search と catalog.py で確認。保存版1,633件、未試聴0件、元音色とWAV照合・形式・長さ・測定・説明のエラー0件、重複波形0件、余韻の末尾到達0件。44.1 kHz・24 bitステレオ、約3.01 GB。専用プロジェクト保存・空チェーン確認。HTML全音声リンク、node --check、git diff --check 成功。音量の正規化は行わず同一フェーダー条件を保持。コミット・プッシュは行っていない。
- 残件・障害なし。試聴一覧を再生成する場合は bitwig-mcp で python3 ~/.bitwig-mcp/category-auditions/catalog.py を実行する。

## フェーズ4 類似プリセット検索（完了）

- PresetSimilarity、PresetSearch、PresetLibraryTool、PresetSimilarityTest、PresetLibraryToolTest、README、tools/PRESET_SEARCH.md を追加・更新。測定済みの基準音から別音源の候補を帯域・立ち上がり・余韻・左右差で順位付け。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。32件成功。索引コピーに対する全基準音の検証で1,591件は同条件、42件は条件解除で別音源の候補を確認。
- before-similarity.backup へ退避後に導入。終了要求は -128 だったが通常再起動後に tools/bitwig-mcp.py list --schema と preset_index、preset_search で確認。1,633件、Serum 2 のパッドから別音源175件、Xpand!2 絞り込み、条件解除時に自身を除く1,632件を確認。git diff --check 成功。聴感による重みの調整は未実施。残作業・障害なし。再検証は README の類似検索例を使用。コミット・プッシュなし。

## フェーズ5 試聴一覧の類似検索と比較（完了）

- bitwig-mcp/tools/audition/{build.py,index.html,similarity.js,test.js} と README に実装・手順を追加。ローカルの catalog.py と auditions.html は .before-phase5 に退避して更新。JSON と WAV は保持。
- node tools/audition/test.js、node --check、git diff --check 成功。全1,633件の測定と相対 WAV パスを照合。全件を基準にして同条件候補なし42件、条件を広げると全件に別音源候補あり。
- 消音したテスト用 Chrome で幅1160と390、Serum 2 のパッドから175件、最上位0.921、音声の再生位置、A→B 自動遷移、候補変更とキー操作、一覧復帰、0件から条件解除を確認。聴感評価は未実施。障害・残作業なし。再生成は bitwig-mcp で python3 tools/audition/build.py。コミット・プッシュなし。

## フェーズ6 HTML から選択トラックへ読み込み（完了）

- BitwigMcpExtension、JettyServerManager、McpServerManager、AuditionServlet、PresetIndex、BitwigApiFacade、SelectedPresetTarget、対応テスト、tools/audition/{build.py,index.html}、README を変更。選択トラックとメインチェーンを照合し、試聴済み保存版を追加または置換。HTML と拡張は before-phase6.backup に退避して導入。通常終了要求は -128、再起動後の登録を確認。
- JDK 21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全34件成功。node tools/audition/test.js、生成版の node --check、全1,633件のボタン処理と ID・ハッシュの照合、git diff --check 成功。
- Master の拒否を確認。画面クリックでは選択が変わらず、専用 Category Auditions 内で create_track した Inst 2 を使用。確認ページの GET・POST で Hive の AZ 2015 を追加、Serum 2 の PD - Saddie に置換。各回に device_chain_list で照合し project_undo 3回で元の3トラックと空チェーンに復帰。ブラウザーのポップアップ実操作は未検証。残作業・障害なし。再確認は README の選択トラック手順を参照。エージェントによるコミット・プッシュなし。

## フェーズ7 試聴一覧のお気に入り（完了）

- tools/audition の build.py、favorites.js、index.html、test.js と bitwig-mcp/README.md を更新。プリセット ID でブラウザに保存し、星による登録・解除、限定表示、比較、JSON 退避・追加取り込みに対応。Bitwig の登録内容は変更しない。
- node tools/audition/test.js、node --check、git diff --check 成功。一時プロファイルの Chrome で保存後に再起動し、登録復元・同音源比較・候補解除・一覧復帰・0件表示・異音源比較を確認。既存 HTML を .before-phase7.backup に退避して python3 tools/audition/build.py で更新し、全1,633件の埋め込みデータと WAV リンクを照合。再生成は bitwig-mcp で同コマンド。残作業・障害なし。コミットとプッシュなし。

## フェーズ8 試聴一覧と Bitwig Favorites 双方向同期（完了）

- BitwigPresetFavorites、PresetIndex、FavoriteSync、AuditionServlet、McpServerManager、JettyServerManager、favorite-sync.html、対応テスト、tools/audition の index.html・favorites.js・test.js、README を変更。手動で確認し、初回は和集合、以降は前回登録状態から追加・解除を判断。照合できない項目は保持。
- JDK 21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全35件成功。node tools/audition/test.js、生成 HTML の node --check、git diff --check 成功。拡張と一覧を before-phase8.backup に退避して更新。専用プロジェクト Category Auditions を保存し Bitwig を再起動。
- 実機で全1,633件を照合、217件登録。未登録 Hive 1件で追加・解除と双方への反映を検査し、元の217件の一致、再同期の変更0件、確定再利用拒否、無効 ID 除外を確認。別途、一時 Chrome と模擬サーバーで一覧と確認画面の通信と保存完了を検証。普段のブラウザへの同期は実施していない。残作業・障害なし。再検証は README の同期手順を参照。コミット・プッシュなし。

## フェーズ9 コレクション分類と双方向同期（完了）

- BitwigPresetCollections、BitwigPresetFavorites、AuditionServlet、FavoriteSync、favorite-sync.html、関連テスト、tools/audition の collections.js・build.py・index.html・test.js、README を変更。多重所属・絞り込み・比較・分類 JSON・通常コレクションごとの手動同期を実装。旧版は before-phase9.backup に退避して導入。
- 初回実機で省略した JSON 真偽値に対し HTTP 409 を確認。Boolean に修正し回帰テスト追加。JDK 21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全38件、node tools/audition/test.js、生成 HTML の node --check、git diff --check 成功。Chrome 一時環境と模擬サーバーで複数所属、比較、両側の作成フローと星同期を確認。
- 再起動後、実機で通常コレクションの列挙、1,633件照合、未所属の Hive 1件による追加・解除双方向、差分0、予約名・重複拒否を確認。通常コレクションの保存ファイルは元とバイト一致、Favorites 217件の集合も不変。新規作成は実機プレビューまで、確定は模擬ネイティブでテスト。実ユーザーの分類の一括同期は実行せず。残作業・障害なし。再検証は README 参照。コミット・プッシュなし。

## フェーズ10 コレクションの改名・削除と双方向同期

- 目的・完了条件：分類と同期履歴を保った改名、確認付き削除、両方向の変更検出と衝突防止を実装・検証。前回差分確認済み。
- 本体の通常コレクションで改名 on.DkT(String)、削除 mw.EsT(on) とファイル参照を javap で確認。同期単位を1件とし、照合不能時は明示選択、変更前バックアップと再検査を行う。
- Java 側にプレビュー・再検査とバックアップ付き変更処理を追加。Gradle test bwextension 成功。HTML 側に改名・削除待ち・復元と対応履歴を追加。
- 確認画面と履歴テスト追加。node tools/audition/test.js、Gradle test bwextension、1633件 HTML 一時生成と git diff --check 成功。
- 一時コレクションで改名後の所属・識別情報保持、重複拒否、削除、バックアップ2件、既存状態不変、Favorites 217件を確認。Chrome で従来の3経路成功。Bitwig 先行改名時の表示順位と追加テストを調整済み。
- 完了。bitwig-mcp の tools/audition/{index.html,collections.js,test.js}、BitwigPresetCollections.java とテスト、FavoriteSync.java、favorite-sync.html、README.md を更新。最終版の Gradle test bwextension 39件成功、node tools/audition/test.js と git diff --check 成功。隔離 Chrome で両方向の改名と削除4経路をモック検証。拡張・HTML を退避後に配備・再起動し、実機の一時コレクションで改名・削除と既存状態保持を再確認。残作業・障害なし。コミット・プッシュなし。

## フェーズ11 全コレクションの一括双方向同期

- 目的・完了条件　既存の単体同期を保ち、両側の通常コレクション全体を列挙・プレビューし、一括確定と競合保留・再検証を実装する。前回記録と差分を照合済み。
- tools/audition の一覧・ストアに一括の保存確認を追加。favorite-sync.html で両側の分類を照合し、確定直前に FavoriteSync が返す対象 ID と統合結果を再比較する。
- Node テストの変数名重複を修正し node tools/audition/test.js、Gradle test bwextension 39件、git diff --check 成功。
- 最初の実機混合テストでは7件中5件成功、Bitwigでの削除・新規作成同時発生の2件を安全側で保留。既存データ不変。曖昧な2件は既定オフ、別の分類と確認した場合に選択できるよう調整。
- 更新画面と実機で混合7件の双方向一括処理成功、所属確認と既存状態不変を確認。別テストでプレビュー後の変更を模擬し0件で停止。README.md 更新、Node と git diff --check 成功。
- 完了。bitwig-mcp/tools/audition/{index.html,collections.js,test.js}、FavoriteSync.java、favorite-sync.html、README.md を更新。バックアップ後に最終版を配備・再起動し preset_search の接続確認。隔離 Chrome と本体でテスト用7件の一括処理・所属・片付けを再確認。既存コレクション不変、試聴 1633 件、Favorites 217 件。残作業とブロッカーなし。コミット・プッシュなし。

## フェーズ12 お気に入りと全コレクションの一括双方向同期

- 目的・完了条件　お気に入りと通常コレクションを同じ画面で確認・選択し、一括で双方向に反映。個別同期と削除確認を保ち、混合・単独・変更検出を検証する。前回進捗と差分を照合済み。
- tools/audition/index.html と favorite-sync.html を変更。お気に入りを専用経路で先に同期し、コレクションと別々の基準・対象で検査保存する。混合・空・保留・旧経路の Node テストと HTML 1633件生成、git diff --check 成功。
- Gradle test bwextension 成功。隔離 Chrome で混合・お気に入り単独・お気に入り選択解除・再照合不一致停止の4ケース成功。README.md に操作方法を追記。
- 完了。bitwig-mcp/tools/audition/{index.html,test.js}、src/main/resources/favorite-sync.html、README.md を更新。バックアップ後、拡張と1633件 HTML を配備し再起動。Java 39件、Node、git diff --check、隔離 Chrome で従来の個別3経路も通過。実機と隔離 HTML でお気に入り217件の取り込みと検証用コレクション7件を同時に確定し成功8件。検証用分類を片付け、既存の所属・お気に入りIDに変化なし。残作業・障害なし。コミット・プッシュなし。

## フェーズ13 お気に入りと全コレクションの自動双方向同期

- 目的・完了条件　明示開始したセッションでお気に入り・通常コレクションの変更を繰り返し双方向に反映。競合と削除を保留し、停止・切断復帰と手動同期の互換性を検証する。進捗と実差分を確認済み。
- Safari で検索結果が出ないとの追加報告。件数も空のため初期化エラーを疑い、標準 WebKit の隔離テストで確認中。自動同期の一覧側の開始・停止・スナップショット更新と Java の変更検出を追加。
- macOS 標準 WKWebView と Safari 実機で配備済み HTML の初期化が成功。Safari の piano 検索は91件。画像の空欄は再現できず原因未特定。無効時案内と初期化エラー表示を追加する。
- サーバー画面に開始確認・単一実行ロック・30秒間隔の照合・中断・再試行を追加。自動削除は行わず、名前の照合不能も保留。Safari の無効時案内と初期化失敗表示を追加。
- 更新後の WKWebView で piano 検索表示と file の送信元 null を確認。Gradle test bwextension、Node テスト成功。隔離 Chrome 4巡で通信エラー後の再試行・変更なし時の保存省略・削除保留・停止を確認。
- README.md に自動同期と Safari の確認手順を追記。初回実機テストは8項目中7更新・削除1保留。テスト側が同じ照合結果を2回読んで停止したため、完了時刻の変化を待って再検証中。
- 実機の反復検証で検証スクリプトの初回限定条件（お気に入り空）を修正。2巡目は保存済みの217件と一致することを確認する。手動一括の4ケース、Node、Java 39件、差分チェック成功。
- 完了。bitwig-mcp の tools/audition/{index.html,test.js}、favorite-sync.html、BitwigPresetCollections.java とテスト、FavoriteSync.java、README.md を更新。実機で隔離した一覧と本体の自動同期を2巡確認（31秒差、初回7更新、次回3更新、削除1件保留）。停止と所属確認成功。検証用データ片付け後も通常1件・Favorites 217件不変。配備済み HTML を WKWebView で再確認。コミット・プッシュなし。

## フェーズ14 日本語・自然言語プリセット検索

- 目的・完了条件　HTML と preset_search に共通の語彙と測定値による順位付けを導入し、既存検索と併用、実データの一致を確認。開始時の差分なし。Safari 検索の前回記録を確認。
- 共通辞書 preset-language.json と PresetLanguage.java、PresetSearch、PresetLibraryTool に自動・自然言語・キーワード切替と測定値による順位付けを追加。ビルドと HTML 統合へ。
- HTML と MCP の共通辞書、日本語・英語境界と検索方式を実装。初回 Java テストでメタデータ検索2ケースが不一致、自動判定の条件を調整し再検証中。ユーザー指示により Safari 操作なし。
- ユーザー追加指示によりエージェント向け応答を優先。自然言語は既定5件で rank・根拠・ID、preset_id で詳細参照を追加。従来検索の詳細応答を保持。
- Java・Node・git diff --check 成功。HTML は一時ディレクトリに1633件生成。MCP 優先で配備先 HTML は更新せず Bitwig 拡張を退避・更新する。
- 実機の9検索で総数・上位5件一致。Spire が名前の部分一致も拾うため語彙に音源名を追加し厳密に制限。
- 完了。bitwig-mcp の PresetSearch、PresetLanguage、PresetLibraryTool とテスト、preset-language.json、tools/audition/{build.py,index.html,language.js,test.js}、README.md を更新。Gradle test bwextension 42件、node tools/audition/test.js、git diff --check 成功。配備再起動後、実機と一時生成 HTML の検索スクリプトを Node で9問照合し、全件数・上位5件 ID 一致。Spire 限定18件、ピアノ91件、エレピ70件。プラック5件の JSON は agent 1516バイト、full 6127バイト。ID詳細も確認。ユーザー指示により Safari 操作なし。残作業・障害なし。コミット・プッシュなし。

## フェーズ15 音響特徴量と感覚タグ

- 目的・完了条件　既存1,633件の WAV を再解析し、測定値・感覚タグ・AI検索を実装。元 WAV とプリセットは維持し、全件の照合と MCP 実機検証を行う。フェーズ14未コミット差分と記録を照合済み。
- 1,633件の WAV・索引一致、約3GB 44.1kHz 24bit。PresetAcoustics と PresetWavMeasurements にステレオ FFT、ラウドネス、包絡の追加測定を実装し、キャッシュ測定版を更新。
- Reanalyze.java を追加。4ワーカーで SHA-256 照合、全件測定後に一時 JSONL を出力。索引反映前に分布と既存値を検査する。
- 初回測定で全1633件の SHA・旧測定値一致。LUFS は1632件（1件ゲート未満）、6dB 減衰は1485件。FFmpeg ebur128 5件の差0.05 LU以下。分布を基に感覚タグとスコア、MCP の検索・詳細・辞書を拡張。
- 全件にタグ生成完了。bright 443、evolving 374、punchy 489。publish_analysis.py で全件照合しバックアップ付き更新を用意。
- 完了。bitwig-mcp の PresetAcoustics、PresetTone、PresetWavMeasurements とテスト、BitwigPresetAudition、PresetPreview、PresetPreviews、PresetSearch、PresetLanguage、PresetLibraryTool、辞書、tools/audition の再解析・反映・検索処理、README.md を更新。Gradle test bwextension、node tools/audition/test.js、git diff --check 成功。元データ退避後 SQLite と一覧 JSON、軽量 JSONL に反映し integrity_check 正常。再起動後 MCP 日本語6例・タグ5通り・詳細参照、100件ずつ全件のIDとタグを照合し1633件一致。全件9指標あり。再生成・Safari 操作・コミット・プッシュなし。残作業・障害なし。

## フェーズ16 ジャンル・役割による推薦

- 目的・完了条件　フェーズ15の9指標と実測値を活用し、AIからジャンルと役割を指定して根拠付き候補を取得できる preset_recommend を実装。既存差分と完了記録を照合。実機で順位、絞り込み、ID連携を確認する。Safari 操作なし。
- 1,633件のカテゴリ別中央値を確認し、12ジャンル・16役割の目標値と日英別名を preset-profiles.json に設定。実曲を解析しない推薦として設計し、BPM は余韻の目安に使用。
- PresetRecommender、PresetRecommendationTool、McpServerManager を追加・更新。計測済み保存版のみ、役割とジャンルの適合度、自然言語、BPM、必須・除外タグ、任意の Favorites 加点と音源分散を実装。
- 初期テスト成功。実データの役割別候補数は21〜425件。応答に役割・ジャンル別の適合度を追加し、全192設定を合成候補ありで検証。
- 完了。bitwig-mcp の PresetRecommender、PresetRecommendationTool と各テスト、McpServerManager、preset-profiles.json、README.md を更新。Gradle test bwextension 47件、node tools/audition/test.js、git diff --check 成功。退避配備・再起動、preset_recommend 登録を確認。合成候補で全192設定、実機で12ジャンルと16役割を網羅する16例、日英指定・お気に入り優先・必須除外・再現性・ゼロ件・preset_search による詳細取得を検証。Safari 操作・コミット・プッシュなし。残作業・ブロッカーなし。

## フェーズ17 連続試聴と音量補正

- 目的・完了条件　preset_audition_batch で指定 ID または推薦結果の既存 WAV を音量補正し、連続 WAV と順序・時間・比較情報を返す。HTML と Safari は使用しない。前回差分・進捗を照合済み。合成音と実機で出力、ピーク、ラウドネス、順序と元データ保持を検証する。
- PresetBatchAudio、PresetAuditionBatch、MCP 登録・推薦スキーマ共有を実装。2 パスで既存の K 特性測定を使い、全曲共通の上限と元の長さを維持。合成音テスト・配備・実機検証に進む。
- 既存テストと拡張ビルドが成功。PresetWavMeasurementsTest と PresetAuditionBatchToolTest に比較・入力検証を追加し、再実行。
- Gradle 全49件成功。旧拡張を before-phase17.backup に退避し配備、Bitwig 再起動後に list で確認。Category Auditions で推薦3件と A→B→A の2通り、FFmpeg ebur128、間隔、ピーク、JSON、元 WAV の SHA-256 一致を確認。README を更新。
- 完了。bitwig-mcp の PresetWavMeasurements、PresetAcoustics、PresetBatchAudio、PresetAuditionBatch、PresetRecommender、PresetRecommendationTool、PresetAuditionBatchTool、McpServerManager、上記2テストと README.md を更新。`./gradlew --offline --settings-file local.settings.gradle.kts test bwextension`、`python3 tools/bitwig-mcp.py --wait 35 list`、実機での preset_audition_batch 呼び出し、git diff --check に成功。19秒の3区間とも −21.7 LUFS、最大 −1 dBFS。残作業・障害なし。再検証は README の推薦例を実行し各区間を atrim と ebur128 で測定する。

## フェーズ18 プリセット評価履歴

- 目的・完了条件　preset_rate で試聴後の点数・採否・理由を永続化し、履歴照会と推薦・連続試聴の順位反映を検証する。既存差分とフェーズ17の完了記録を照合済み。実データに架空の評価を残さない。
- PresetRatings と PresetRateTool を追加。別 SQLite に追記して1〜20件の一括保存とページ付き履歴に対応。現在の音色バージョンに限り、用途別の最新評価、次に共通評価を使う。
- 推薦と連続試聴に feedback、rank_score、use_ratings を追加。PresetRateToolTest で一括保存、再読み込み、用途別順位、解除、ページ送り、入力拒否を検証する。
- Gradle test bwextension 全51件成功、失敗・スキップなし。git diff --check 成功。実機では既存拡張を退避して配備し、読み取りのみで確認する。
- 実機の Category Auditions で再起動後に list、preset_rate history、preset_recommend の use_ratings 有無を照合。履歴0件で同じ3候補・同点、評価DBの作成なし。README に利用例、採点規則、履歴取得と解除を記載。
- 完了。bitwig-mcp の PresetRatings、PresetRateTool、PresetRecommender、PresetRecommendationTool、PresetAuditionBatch、McpServerManager、PresetRateToolTest、README.md を更新。`./gradlew --offline --settings-file local.settings.gradle.kts test bwextension` 51件成功。旧拡張を before-phase18.backup に退避。再確認は `python3 tools/bitwig-mcp.py --wait 35 list` と README の履歴取得例、書き込みはテスト用 DB で検証。git diff --check 成功。残作業・障害なし。

## フェーズ19 未評価の類似音色への好みの反映

- 目的・完了条件　既存の評価と音響特徴量で未評価の候補の推薦順位を調整し、根拠、無効化、連続試聴への反映を検証する。フェーズ18の差分・完了記録を確認済み。本番履歴には架空の評価を登録しない。
- PresetPersonalization、推薦・連続試聴・共有スキーマに音響類似度と感覚6指標の近傍補正を追加。該当する直接評価は優先し、強度と未評価フィルタに対応。テスト3ファイルを更新し全件実行。
- 初回テストで連続正弦波の末尾が打ち切り扱いとなり類似判定の対象外。合成テスト素材に 0.3 秒の無音を付けて再検証。実索引は全1,633件が余韻測定済み。
- Gradle 全53件成功。索引コピーの一時 DB とビルド済み拡張で Kawaii Future Bass / Pluck の推薦を検証。LD Telescope の仮評価により21件が対象となり LD Tropical は2位から1位または8位へ変動。git diff --check 成功。実機配備へ進む。
- 実機の再起動後に MCP list、preset_rate history、preset_recommend を確認。実履歴0件で no_signals と disabled の候補・順序は一致。README に API・スコアと根拠を記載。
- 完了。bitwig-mcp の PresetPersonalization、PresetRecommender、PresetAuditionBatch、PresetRecommendationTool、PresetRateToolTest、PresetRecommenderTest、PresetRecommendationToolTest、README.md を更新。`./gradlew --offline --settings-file local.settings.gradle.kts test bwextension` 53件合格、git diff --check 成功。旧拡張を before-phase19.backup に退避済み。再確認は README の推薦例と Gradle テスト。残作業・障害なし。

## フェーズ20 評価履歴に基づく好みの分析

- 目的・完了条件　preset_preference_profile で音響特徴量・感覚タグを高評価と低評価で比較し、ジャンル・役割別の内訳と根拠件数を返す。前回差分と進捗を照合済み。合成データ、索引コピー、本番の読取で検証する。
- PresetRatings に最新評価の読取、PresetPreferenceProfile に用途別の統計、PresetPreferenceProfileTool と McpServerManager に API 登録を実装。共通評価と用途別の混同を避け、点数ゼロは中立として分離。
- PresetRateToolTest に2種類の合成音と分析テストを追加。未評価、再評価、解除、無効な WAV、用途別、ページング、入力検証を含めて実行。
- Gradle 全56件成功。索引コピーで仮の評価12件を2用途に分け、各6件の比較、タグと感覚指標の差を確認。git diff --check 成功。実機配備へ。
- 実機で Bitwig 再起動後の list、新 API の全体・genre_role・Trance とパッドの別名解決、no_ratings と履歴不変を確認。README に集計方法と使用例を追記。
- 完了。bitwig-mcp の PresetPreferenceProfile、PresetRatings、PresetPreferenceProfileTool、McpServerManager、PresetRateToolTest、README.md を更新。`./gradlew --offline --settings-file local.settings.gradle.kts test bwextension` 全56件成功。旧拡張は before-phase20.backup へ退避済み。git diff --check 成功。再確認には README の分析例と一時 DB のテストを使用。残作業・障害なし。

## フェーズ21 好みの分析結果を用途別推薦へ反映

- 目的・完了条件　同一ジャンル・役割の直接評価をフェーズ20と同じ方法で分析し、推薦と連続試聴へ自動反映。補正の根拠・強度・無効化・評価不足時を検証。前回差分と完了記録は照合済み。実環境に仮評価を残さない。
- PresetPreferenceProfile の共通集計を PresetProfileRanking から使用。用途が一致する高低各3件以上から未評価候補を最大±3点補正。PresetRecommender、PresetRecommendationTool、PresetAuditionBatch に設定・適用状態・要因を追加。
- 合成音8件の統合テストと強度検証を追加。共通評価の除外、正負の補正、連続試聴、無効化、解除を含め全件実行。
- Gradle 全57件成功。実索引コピーで各用途に仮評価6件を登録し、類似補正を固定して profile_strength 0 と1を比較。PL Pine は6位から4位、Flutey Pad Maker+ は2位から1位、fit は不変。git diff --check 成功。実機配備へ。
- 実機は Category Auditions で再起動後に MCP list、preset_preference_profile、preset_recommend と preset_rate history を確認。履歴0件、insufficient_data と disabled は同順。README の使用例と補正規則を更新。
- 完了。bitwig-mcp の PresetPreferenceProfile、PresetProfileRanking、PresetRecommender、PresetRecommendationTool、PresetAuditionBatch、PresetRateToolTest、PresetRecommendationToolTest、README.md を更新。`./gradlew --offline --settings-file local.settings.gradle.kts test bwextension` 全57件成功。旧拡張は before-phase21.backup に退避。git diff --check 成功。再検証は README の比較例と一時 DB の結合テストを使用。残作業・障害なし。

## フェーズ22 評価不足時の段階的な推薦

- 目的・完了条件　推薦・連続試聴に用途一致、同じ役割、同じジャンル、全体の順で好みを反映し、採用範囲、根拠件数、無効化を検証する。前回差分と進捗を照合済み。本番履歴にはテスト評価を保存しない。
- PresetRatings の1回の読取を直接評価・類似度・プロファイルで共有。PresetProfileRanking で exact、role、genre、overall の順に異なる ID の件数を比較。PresetRecommender と PresetRecommendationTool に profile_fallback と採用範囲の記録を追加。
- PresetRateToolTest と PresetRecommendationToolTest に全範囲の優先順位、重複、無効化、解除、無効 WAV、試聴の検証を追加。全テスト・ビルドを実行。
- Gradle 全59件合格。索引コピーで Kawaii Future Bass / Pluck の仮評価6件から4範囲を確認。Trance / Pluck では role により LD Telescope が5位から4位、適合度は不変。git diff --check 成功。実機配備へ。
- Bitwig 再起動後に MCP list、推薦の既定値と profile_fallback=false、履歴照会を確認。履歴0件、4段階と1段階で同順、scope=none。README を更新。
- 完了。bitwig-mcp の PresetRatings、PresetProfileRanking、PresetRecommender、PresetRecommendationTool、PresetRateToolTest、PresetRecommendationToolTest、README.md を更新。`./gradlew --offline --settings-file local.settings.gradle.kts test bwextension` 全59件合格。旧拡張は before-phase22.backup に退避。git diff --check 成功。再確認には README の比較例とテスト DB を使用。残作業・障害なし。

## フェーズ22後の MCP 検索の改善検討

- 目的・完了条件　実装と読取専用の検索例を照合し、再現できる課題と優先順位を提示。フェーズ22の記録と未コミット差分は照合済み。実装や評価履歴は変更しない。
- 完了。PresetLanguage、PresetSearch、PresetRecommender と MCP スキーマを確認。bitwig-mcp で python3 tools/bitwig-mcp.py call preset_search と preset_recommend を用いた読取検証で「少し」の必須語化、「明るすぎない」と「暗い」の上位5件一致、年代・ジャンル併記の0件、索引10,008件中試聴1,633件を確認。変更は進捗・知見のみ。実装は検討対象のみ、残作業・障害なし。再検証は view=agent、has_preview=true で各語を比較。

## Spire Factory Sounds の変換検証

- 完了。Python の SQLite 読み取りと JSON 検査で1,079件一致。721項目929件と722項目150件から各1件を一時変換。Category Auditions で device_manage、plugin_parameters、device_preset_save により両方の復元を確認。ベースは初期状態を挟んだ再読込も合格。追加デバイス削除後 device_chain_list は元の1台、workspace.db の shasum は前後一致。
- 変更は .agents/bitwig-mcp-spire.md と本記録。変換手順と UUID の制約は同文書に記載。ブロッカーなし。一括登録・聴感比較は対象外。次回は全件の固有 ID と重複管理を設計する。

## Spire Factory Sounds の一括変換

- 完了。CLAP/Factory Sounds の9フォルダーに1,079件を新規保存。ローカル対応表を作成し、.agents/bitwig-mcp-spire.md に検索方法を記載。既存ファイルの上書きなし。
- 一時作業用 Python の batch.py build と verify で元の778,109値、内部メタデータ、ZIP、UUID、配置後の SHA-256 を全件照合。BA Yellow Pills と LD Belgrano は実機の plugin_parameters で721/722項目がそれぞれ全一致。追加デバイスを削除して元の構成を確認。workspace.db の shasum 不変。
- preset_index refresh は変更1,079、削除0、警告・エラーなし。preset_search で1,079件、SQLite 読み取りで全パス、CLAP ID、分類の有無、タグとコメントを照合。残作業・障害なし。試聴レンダーは今回の対象外。

## Spire Acid PSY Trance の変換

- 完了。CLAP/Acid PSY Trance に42件を新規配置し、ローカルに ID 対応表を保存。.agents/bitwig-mcp-spire.md に手順を追記。一時スクリプト python3 acid.py build / verify で30,324値、メタデータ、UUID、配置後のハッシュが一致。preset_index refresh は変更42、削除0、エラーなし。preset_search で42件。Kit 01 Acid 2 140 A# の実機読み戻しは722値一致。追加デバイスを削除し元の構成と workspace.db の shasum 不変を確認。残作業・障害なし。

## Spire Psytrance Fusion の変換

- 完了。CLAP/Psytrance Fusion に64件を新規保存し、ID 対応表と .agents/bitwig-mcp-spire.md を更新。一時スクリプト python3 fusion.py build / verify で46,208値、メタデータ、UUID、保存後ハッシュを照合。preset_index refresh で変更64、削除0、エラーなし。preset_search で64件、ARP Bad Trip は実機で722値一致。追加デバイスを削除し元構成と workspace.db の shasum 不変を確認。残作業・障害なし。

## Spire Trance Essentials 2巻の変換

- 完了。CLAP に巻別で102件と112件を新規保存し、対応表と .agents/bitwig-mcp-spire.md を更新。一時スクリプト vol1.py / vol2.py の build と verify で154,508値、内部メタデータ、UUID、ハッシュを確認。preset_index refresh は変更214、削除・エラーなし。preset_search で両巻の件数と SQLite で全パス・分類・タグ・説明・CLAP ID が一致。ARP ART-Sync と ARP Hot Space は実機で各722値一致。追加デバイスを削除し元構成と workspace.db の shasum 不変を確認。残作業・障害なし。

## Spire CLAP 全1,527件の試聴 WAV と解析

- 完了。専用コピーで一時スクリプト play.py pilot / run、long.py、retry.py、settle.py、midtail.py を使い、preset_preview で1,399件生成、Nhato 128件は検証して再利用。元の Category Auditions に復帰しエンジンと既存 Spire を確認。コピーのタブは開いたまま。
- exportspire.py publish で全1,527件のステレオ44.1kHz/24bit、ピーク、帯域、解析、プリセットと WAV のハッシュ、検索結果を確認。2,979,985,476 bytes。2組の同一 WAV は元パラメーターも一致。ARP Amalgama と ARP Fluidity Drops は延長でピーク超過、20拍版の余韻は下限値。聴感による全件確認は対象外。
- ~/.bitwig-mcp の preset-previews、preset-index.sqlite3、category-auditions 内の auditions.json、auditions.html、preset-agent.jsonl を更新。旧一覧は before-spire-dljx9jk4 に保管。全3,032 ID 一致。知見は .agents/bitwig-mcp-spire.md。残作業・ブロッカーなし。

## Spire CLAP 全1,527件の日本語説明

- 完了。一時スクリプト describe.py preview / apply で ~/.bitwig-mcp/before-spire-description-20261226 に原本、索引、一覧と更新計画を保管。全件 ready、先頭1件の試行後に残り1,526件を処理し再読込は全件 unchanged。Factory の既存109件と Nhato の旧試聴文128件を保持。元の CLAP 音色バイト列と WAV ハッシュは全件一致。
- preset_index refresh 後に検証済み対象の preset_previews.version と auditions.json の stamp を同期。試聴総数3,032件、preset_search で全1,527件の説明と解析を確認。.agents/bitwig-mcp-spire.md に照合手順を記録。残作業・障害なし。

## Spire CLAP Favorites 同期

- 完了。一時スクリプト syncfav.py preview / apply で spire_favorite_sync を実行。11フォルダーで169件の対応を確認し、既存 Nhato 25件を保持、Factory 59件と User 85件を追加。再プレビュー全169件 already_favorite。workspace.db と CLAP 全1,527ファイルの SHA-256 は前後一致。.agents/bitwig-mcp-spire.md に手順を追記。残作業・障害なし。

### Serum 検索範囲の確認（完了）

- preset_index status、preset_search、Python の拡張子集計で照合。旧 Serum は INVALID_PARAMETER（fxp 1,712、保存版 7 は対象外）。Serum 2 はネイティブ 746、試聴付き保存版 278。拡張子を除いた同名 13。変更は進捗記録のみ。残作業・障害なし。再確認は同じ検索と集計を行う。

### 初代 Serum 保存版検索（実装・導入完了）

- PresetIndex、PresetSearch、PresetLibraryTool、preset-language.json、PresetLibraryToolTest、README を更新。初代と 2 の同名保存版を分離し、日本語検索の音源名も区別。JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功（60件）、git diff --check 成功。
- 旧版バックアップ後に導入し cmp 一致。新版の PresetIndex.local().refresh() で追加7、再利用11,407、削除0、警告なし。検索パス集合は初代7件と一致、Serum 2 保存版278件を維持。再起動後 tools/bitwig-mcp.py list で preset_search を確認。稼働中の MCP で plugins=["Serum"] の結果は全7件が初代の bwpreset。実ファイルのパス集合と完全一致。残作業・障害なし。

## ZENOLOGY 検索範囲の確認（完了）

- preset_search で保存版2件（has_preview=true も2件）、native 0件、「明るいブラス」1件。find で保存版2件と照合。変更は進捗と .agents/bitwig-mcp.md のみ。残作業・障害なし。再確認は同じ検索を実行。

## ZENOLOGY ローカル音色調査（完了）

- 進捗と .agents/bitwig-mcp.md のみ更新。Python で32バンクのヘッダーを .fzi 名と照合。pypdf と pdfplumber で12冊から740件を確認、698件に分類あり、42件はキット表。rg と PDF 照合で保存済み2音色の所属は未特定。調査の残作業なし。内蔵12・追加8は付属一覧なし。範囲拡大時はプラグインのブラウザーからの取得可否を確認する。

## ZENOLOGY ブラウザー調査（完了）

- 一時ホストを clang / clang++ でビルド。VST3 の初期表示時の異常終了は状態同期・待機追加後に解消。Python で AU/VST3 の全表示行を照合、cmp で内蔵4,217件・50カテゴリーの CSV 一致。User 128件は全て初期枠で除外。ローカルに zenology-browser-2.0.9.csv を保存。変更は進捗と .agents/bitwig-mcp.md のみ。調査の残作業なし。追加20バンクは両形式で表示されず原因未特定。再調査時は通常の DAW 上で BANK All の表示と追加パックの利用状態を照合する。

## ZENOLOGY 内蔵音色の検索統合（完了）

- ZenologyCatalog、NativeIndex、PresetIndex、PresetSearch、PresetLibraryTool、NativeIndexTest、PresetLibraryToolTest、README と .agents/bitwig-mcp.md を更新。ローカルの 2.0.9 CSV を factory として読み込み、bank と bank_slot を返す。保存版と分離、直接ロードは対象外。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功（62件）。拡張と SQLite のバックアップ後に導入、cmp 一致。新版の PresetIndex.local().refresh() で追加4,217、再利用11,414、削除0。Python で全4,217件・50カテゴリーの CSV と索引が一致。再起動後の preset_search で内蔵4,217・保存版2、PRST_F 0387 の1件、内蔵ブラス260件を確認。残作業・障害なし。再検証は README の検索例を使用。

### Serum 2 ネイティブの保存（完了）

- Serum 2 VST3 の一時ホストで元パスと未編集フラグを照合。746件中113件は保存済み。既存 Serum 2 の Bitwig 形式をひな型に、音色・名前・分類・状態ファイル参照とヘッダーを更新。Factory 598件と Packs 35件をライブラリに排他作成。初代 Serum は未変更。
- 一時作業先 /tmp/serum-convert.hdjHxG の python3 validate.py と publish.py save で新規633件の VST3 復元・パス・音色重複なし、元746件と既存278件の SHA-256 一致。preset_index refresh 追加633、削除・警告なし。preset_search の Serum 2 保存版911、Factory 598、Packs 35。別の実機作業中のため Bitwig トラックへの挿入と発音は未検証。保存の残作業・障害なし。

## ZENOLOGY 一括保存の可否調査（完了）

- 一時ホストと照合スクリプトは /tmp/zenverify.WMpowd。リポジトリ変更は進捗と .agents/bitwig-mcp.md のみ。最初の新規タブ作成は自動承認拒否、ユーザーの明示許可後に実施。独立ホストの BROWSE で12バンク15音色を選択し、状態を取得。Bitwig の一時タブで plugin_preset_export が4/4件成功。device_manage replace_preset と device_preset_save 後も python3 compare.py で各 Comp の差分0バイト。変換直後の preset_category は4件とも空。検証用デバイスを除去し空チェーン確認、元のプロジェクトとエンジンを復元。一時タブは開いたまま。調査の残作業なし。全件実行する場合はファイル名の正規化、既存保全、分類付与と状態照合を組み込む。

### Serum 2 追加633件の試聴・分析（完了）

- 専用コピー Serum 2 Auditions で preset_preview を使用。/tmp/s2-audio.l1qkAq の pilot.py、run.py、quiet.py、tails.py で cat140、44.1 kHz 24-bit ステレオ、settle_ms 600。小音量2件を再録、26件を30拍に延長。7件の余韻は測定下限値。プリセットは変更せず WAV と索引をローカルに保存。
- 全処理終了後 python3 audit.py full で633件の WAV・元データ・測定整合、重複0、エラー0。python3 confirm.py で Factory 598、Packs 35 の ID 完全一致、保存版911件試聴可、未測定0。日本語検索と preset_preview get を両方で確認。空チェーンと音量復元後、元の Spire Auditions とエンジン復帰を確認。試聴タブは開いたまま。残作業・障害なし。

## ZENOLOGY 全4,217音色の保存（完了）

- 既存2件は SHA-256 を前後照合して変更なし。ZENOLOGY/PRST_A〜L に全4,217件を排他作成。ローカル一時作業 /tmp/zenall.vbC5Kw。変更文書は進捗と .agents/bitwig-mcp.md。音色はライブラリだけに配置。
- python3 all.py read で全件を別インスタンスで復元し、音色表示と状態の一致を確認。Bitwig で4件を読み戻して再保存し分類と状態一致。検証トラックは空、元のプロジェクトとエンジンを復元。python3 publish.py install で全件の内部状態・分類とファイルを照合。preset_index refresh 追加4,217、削除・エラー0。python3 dbcheck.py で50カテゴリー全件一致。preset_search で保存版4,219件、PRST_F の Solo Brass 0387 を確認。残作業・障害なし。

### 旧 Serum FXP の Serum 2 化と試聴（完了）

- /tmp/s1tos2.lhmtdB の convert.py、prepare.py、render.py、match.py、publish.py で1,712件を Serum 2 VST3 で読み込み、保存状態を別インスタンスで復元して元パスを確認。既存未編集160件、FXP同一20件、processor同一2件を除き Serum 2/S1 Presets に1,530件を新規作成。元と既存911件の SHA-256 一致。Bitwig は専用コピー FXP Check で3件の再保存成功。削除反映後に空チェーンと元の Spire Auditions・エンジン復帰を確認。試験タブは残した。
- 140 BPM、44.1 kHz、24-bit ステレオ、ピーク約−6 dBFS。25件は30拍に延長し、5件は余韻が測定範囲を超えた。BASS - BBBAKA と BASS - Zenshin は試聴のみ Macro 1 を77%に設定。preset_index refresh 追加1,530、削除・エラーなし。導入版の PresetPreview.analyze と PresetIndex.store で登録。python3 confirm.py で全パス・WAV・保存版と測定値一致、既存測定3,665件不変、Serum 2 保存版2,441件全件試聴可能。日本語3検索、preset_preview get、same_recipe=false の別音源検索で確認。
- ローカルの ~/.bitwig-mcp/preset-previews/serum2-s1-fxp-v1/manifest.json に対応表。検証後に変換中間データのみ削除。リポジトリ変更は進捗と .agents/bitwig-mcp.md のみ。残作業・障害なし。

## ZENOLOGY 追加4,217件の試聴と解析（完了）

- /tmp/zen-audio.WWJcYC の base.py、audio.mm、render.py、warm.py、Measure.java、Register.java で保存版を直接読み出し、140 BPM、44.1 kHz、24-bit ステレオで生成。録音し直したドラム等を差し替え、19件の余韻を延長（2件は64拍）。Bitwig プロジェクトは変更なし。リポジトリ変更は進捗と .agents/bitwig-mcp.md のみ。
- python3 publish.py install と導入版 PresetPreview.analyze、PresetIndex.store により ~/.bitwig-mcp/preset-previews/zenology-prst-v1 に WAV、manifest.json、ZENOLOGY-analysis.csv を配置・登録。python3 confirm.py で4,217件の保存版・試聴ハッシュ、50分類、音響値、既存5,195件と旧2音色WAV不変を確認。8,065,420,348バイト、重複・余韻打ち切りなし。実機 preset_search で PRST_ 保存版 has_preview=true 4,217、false 0。preset_preview get と広がりの検索も成功。一時レンダーのみ整理済み。残作業・障害なし。

## Avenger の検索範囲の確認（完了）

- 目的と完了条件は Bitwig 保存分と音源内の個別音色を区別して検索可否を確認すること。PresetIndex、NativeIndex と稼働中の preset_search を照合。plugins=["Avenger"] で all は bwpreset 5件、has_preview=true も5件、native は0件。各保存分はパックの入口。変更は調査記録のみ。残作業なし。

## Avenger 5パックの音色一覧調査（完了）

- 目的は名前・カテゴリの取得と検索統合可否の確認。/tmp/avcat.WOYhRw の一時 AU ホストと python3 all.py で64のパック別カテゴリ、192画面を取得。read.py、join.py、audit.py、catalog.py で重複部分、行、件数を照合。Factory 978、Factory 2 257、Hardstyle X 145、Love303 1 153、Synthstruments 136。全18分類、同名なし。文字形状からの転記で全件の綴りは未保証。ローカル CSV は cmp 一致。
- bash test.sh で既存ビルドの PresetSearch にメモリ上で1,669件を渡し LD Apollo 1件、Hardstyle X のリード19件。bash aliases.sh で一時コピーにカテゴリ別名とパス抑止を追加しプラック84、ベル52、ボーカル103件。変更文書は .agents/bitwig-mcp.md と本記録。調査の残作業なし。実装時は CSV 読み込みと検索形式を追加し、実機で検証する。稼働版・プロジェクト未変更。

## Avenger 1,669音色の検索統合（完了）

- AvengerCatalog、NativeIndex、PresetIndex、PresetSearch、PresetLibraryTool、NativeIndexTest、PresetLibraryToolTest、README と知見を更新。JDK 21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension はテスト準備の refresh 追加後に全64件成功。git diff --check 成功。
- 旧拡張と DB は ~/.bitwig-mcp/before-avenger-m6XIW4 に退避。導入版 cmp 一致。通常終了要求は -128、再接続時のプロジェクト表示は Spire Auditions から FXP Check に変化。プロジェクトの保存・編集なし。実機 preset_index refresh で追加1,669、再利用22,011、削除0、エラーなし。Python sqlite3 で全件のパック・分類・名前が CSV と一致。実機 preset_search で Hardstyle X リード19、アベンジャーのプラック84、LD Apollo 1、試聴ありは既存保存版5件。検索統合の残作業なし。

## Avenger 一括保存可否調査（完了）

- /tmp/avtest.MjiGT8 で bash makev、一時 VST3 ホスト、python3 gen.py、plugin_preset_export、python3 compare.py、別ホストで restore。5パックの先頭と末尾10件で Comp 完全一致、復元タイトル画像の差分なし。1,669件のパック・分類・音色名パスは大小文字を無視しても重複なし。試験用の .bwpreset は out のみ。shasum -c before で既存5件の一致を確認。
- MCP の replace_preset と device_preset_save で2件の復元名を確認。公開2,561項目にプリセット切替候補なし。track_send_midi のチャンネル1 PC 値1でパラメーターと再保存 Comp は変化なし。左矢印キーと画面上の ◀ の挙動は知見に記載。追加トラックを削除、FXP Check へ戻しエンジン稼働を確認。未保存 New 1 タブは残した。変更は進捗と .agents/bitwig-mcp.md。調査の残作業なし。全件実行時は表示名照合、誤選択時の再試行、分類と出力名調整、重複防止が必要。

## Avenger 1,669音色の一括保存（完了）

- 既存5件を保持し、全5パック・18分類・1,669件を VPS Avenger/<パック>/<分類> に排他保存。ローカル作業は /tmp/avall.i75wlO。リポジトリは進捗と .agents/bitwig-mcp.md のみ。独立 VST3 で選択、取得、同版 Bitwig ひな型による pack.py、verify.py で全件の Comp を復元。表示ずれは個別に再取得。最終 check.py で画像一致1,308、文字照合344、残り17は目視で確認。カタログと画面の綴り差1件、特殊項目1件は知見に記録。
- New 1 で各パック1件ずつ replace_preset、device_preset_save を実行し分類・復元タイトル一致。デバイスを削除し空チェーン確認、元の FXP Check とエンジン稼働を復元。python3 publish.py、preset_index refresh は追加1,669、削除0、エラーなし。python3 confirm.py で全件の配置、カテゴリ、デバイス、内包状態の一意性、195,466,833バイト、既存5件のハッシュ一致を確認。preset_search で保存版の試聴未登録1,669、Hardstyle X リード19件。試聴生成は対象外。残作業なし。

## Avenger 1,669件の試聴と解析

- 完了。/tmp/av-audio.Bin8hD の base.py、render.py、scan.py、variant.py、loop.py で5パック18分類の保存版を発音し PresetPreview.analyze で全件解析。音域変更2件、収録延長18件、反復3件はフェード注記。python3 publish.py install、Register 事前検証と publish、python3 confirm.py、python3 table.py install 成功。ローカル ~/.bitwig-mcp/preset-previews/avenger-253-v1 に WAV 1,669件（3,534,071,036バイト、13,356秒、重複0）、manifest.json、Avenger-analysis.csv を保存。既存登録9,412件、既存5 WAV、元プリセット不変。preset_search の Avenger 保存版は試聴あり1,674、なし0。SQ DidgerBambule も検索成功。リポジトリは進捗と .agents/bitwig-mcp.md のみ。残作業なし。

## Sylenth1 FXB 3,610件の保存版・試聴・解析（完了）

- /tmp/syl.DrLG4R で test.py、audio、work.py、measure.py により両形式計5件の変換・復元・試聴を検証。batch.py と install.py で17バンク全件のスロット・名前・パラメーター一致を確認し Sylenth1/FXB に追加。New 1 で2件の replace_preset と device_preset_save、bw.py 照合に成功。検証デバイス削除後、FXP Check のエンジンを復帰。
- preset_index refresh は追加3,610、エラー・削除なし。retry.py と追加収録を経て publish.py install、Register、table.py install、confirm.py 成功。sylenth1-fxb-v1 に WAV 3,610件（7,069,968,440バイト、重複なし）、manifest.json、Sylenth1-analysis.csv。弱打・試聴時の音量変更・余韻下限の例外を .agents/bitwig-mcp.md に記録。既存保存版567件と既存索引・試聴登録の不変を照合。preset_search の保存版は試聴あり4,177、なし0、bank=FXB で3,610、明るいリード807候補。変更は進捗と知見のみ。残作業なし。

## Sounds サンプル検索の仕様案（完了）


- 目的・完了条件：ライブラリの構成と既存 MCP の機能を照合し、検索仕様と受入条件を文書化する。実装は対象外。
- 調査：os.walk と SQLite 読み取り専用照合で6,024件のパス差分なし。sample_index_search で145 BPMのハイハットループ上位2件を確認。既存検索の拡張を選択。
- bitwig-mcp/tools/SAMPLE_SEARCH.md に仕様と受入条件、.agents/bitwig-mcp.md に登録ルートの制限を記録。python3 で JSON 例を検証、git diff --check 成功。保護ディレクトリへの記録は権限変更で再試行。実装に進む場合は合成素材の分類テストから開始。

## サンプル検索 Phase 1 実装・導入完了

- 目的・完了条件：SAMPLE_SEARCH.md の検索条件、既存索引の補完、互換性を実装し、合成データ、既存索引のコピーと拡張ビルドで検証する。
- 着手：既存差分と検索処理を確認。分類・条件・MCP 入力を追加予定。
- SampleMetadata、SampleFilters、SampleIndex、SampleIndexTool に属性補完、構造化条件と順位付けを追加。JDK 21 とローカル設定でテスト開始。
- 既存テスト・ビルド成功。実索引コピーの初回補完で通常5,580件、WaveTable 444件、145 BPM ハイハットループ63件。合成素材の検索・移行・MCP テストを追加し再実行。
- 追加テストのロガーモックが null を返したため既存テストと同じ実ロガーに変更。実データで見つけた FM と Producer Loops の誤判定を修正し回帰テストを追加。
- JDK 21 で ./gradlew --settings-file local.settings.gradle.kts --offline test bwextension 成功（68件）。索引コピー再検証で145 BPM 63件、150 BPM G#m 35件。導入済み拡張のクラス差分は検索関連のみ。バックアップして差し替え予定。
- SampleIndexTest、README、tools/SAMPLE_SEARCH.md とツール知見も更新。バックアップ後に設置、cmp、JSON 例、git diff --check 成功。再起動後の確認は PROGRESS.md に記録。

## サンプル検索 Phase 1 の反映確認（完了）

- 再起動後の実機検証。初回接続拒否と終了ログを確認し、Bitwig Studio を起動。cmp で導入版一致、python3 tools/bitwig-mcp.py list --schema で新引数、call sample_index_search とチャット MCP で動作を確認。
- Sounds 通常5,580件、WaveTable 444件、145 BPM ハイハットループ63件（±5で69件）、150 BPM G#m と Abm 各35件で上位3件一致。日本語順位、0.5秒以下のループ除外キック366件、0件の提案、上位パスと sources 照合も成功。PROGRESS.md から移動。残作業・障害なし。

## サンプル検索 Phase 2 実装・導入完了

- 目的・完了条件：音響特徴と日本語タグ、類似検索、波形由来のテンポ・調性推定を追加。合成素材とローカル素材で検証し、既存検索の互換性と拡張ビルドを確認する。
- 着手：Phase 1 の実機検証記録、既存差分、SampleAudio を確認。解析環境を調査中。
- SampleSpectrum、SampleAudio、PresetWavMeasurements、SampleAnalysis、SampleIndex、AnalyzeSamples.java で12秒上限の波形解析と差分処理を実装。既存索引のコピーを検証予定。
- 検証用コピーで先頭無音と Ogg 内包 WAV を発見。無音区間スキップ、Ogg 識別、4拍単位との整合を追加。MCP のタグ・類似・推定検索と解析バッチを実装し再検証。
- SampleAnalysisTest に合成音による類似順位、タグ、差分、調性・テンポ、遅延音と MCP 応答のテストを追加。
- 検証用コピーで6,023件解析成功、0.125msの1件を除外。低音とパンチのあるキック153件、類似順位・本人除外・既存検索63件と推定込み64件を確認。利用不可素材の再試行を追加し全テスト再実行。
- 全72テストと bwextension、git diff --check 成功。拡張と実索引をバックアップして、検証済みの差分解析を実索引で実行予定。
- SampleFilters、SampleTone、McpServerManager、SampleIndexTool、README、tools/SAMPLE_SEARCH.md、ツール知見も更新。JDK 21 で ./gradlew --settings-file local.settings.gradle.kts --offline test bwextension、JSON 例、git diff --check 成功。
- 拡張と索引のバックアップは before-sample-phase2-20261226-153110.backup と before-phase2-20261226-153110.backup。cmp 成功。java -Xmx512m -cp build/extensions/BitwigMCP.bwextension tools/AnalyzeSamples.java で Sounds を処理。設置版を CLI で実索引に対して検証し、コピーと件数一致、再解析0件、SQLite quick_check と foreign_key_check 成功。再起動後の確認は PROGRESS.md に記録。

## サンプル検索 Phase 2 の反映確認（完了）

- 再起動後に cmp と python3 tools/bitwig-mcp.py list --schema で設置版・稼働版を確認。call sample_index_analyze の limit=0 で ok 6,023、silent_or_short 1、remaining 0。limit=1 の再実行も processed 0。
- call sample_index_search の日本語タグ2条件でキック153件、上位16件の低域比とクレストファクターを照合。類似キック665件の上位16件で基準パス除外・降順・ファイル実在を確認。推定の有効化で145 BPM ハイハットループ63→64件、Cmaj 2→10件。チャット経由の日本語検索も成功。推定の正確さは未評価。
- PROGRESS.md から完了記録に移動。git diff --check 成功。残作業・障害なし。

## サンプル検索 Phase 3 実装・導入完了

- 目的・完了条件：検索結果または指定順のサンプルを音量を揃えて連続試聴できるようにし、区間・音量・素材保護を合成データと実索引で検証する。
- 着手：既存差分と Phase 2 完了記録を照合し、プリセット試聴処理を調査中。
- SampleBatchAudio、SampleAuditionBatch、SampleIndex、SampleAnalysis、PresetBatchAudio、SampleIndexTool、McpServerManager で検索・順序指定、短音の測定補完、比較 WAV・区間 JSON 出力を実装。ビルド検証開始。
- 既存テスト成功。SampleAuditionBatchTest でピーク制限、短音、A/B/A、遅延、異常系、MCP 経由の検索を追加し再実行。
- JDK 21 の ./gradlew --settings-file local.settings.gradle.kts --offline test bwextension は75件成功。索引コピーから WAV、Ogg、MP3、冒頭約12秒無音の素材を連結し FFmpeg ebur128 で各区間 −20.4 LUFS、最大 −1.0 dBFS、無音間隔を確認。設置と実索引での比較用キック出力予定。
- README.md、tools/SAMPLE_SEARCH.md、ツール知見に手順を追加。JSON 例・git diff --check 成功。旧版を before-sample-phase3-20261226-155026.backup に保存し、設置後 cmp 成功。設置版を JDK 21 から呼び、実索引のキック5件で各 −20.0 LUFS、500 msの無音、3.292秒を確認。稼働版は旧ツール一覧のため再起動後の確認を PROGRESS.md に残す。

## サンプル検索 Phase 3 の反映確認（完了）

- 再起動報告後の実機確認。cmp 一致。初回は接続拒否と終了ログを確認し Bitwig Studio を起動。python3 tools/bitwig-mcp.py list --schema、call sample_index_search、call sample_audition_batch に成功。
- README のキック5件は検索順と一致。FFmpeg ebur128 の区間再測定は全件 −20.0 LUFS、間隔500 ms。先頭2件の A/B/A は全区間 −22.0 LUFS、間隔250 ms、A の PCM が完全一致。両方の JSON と応答、WAV 形式、無音、ピーク、元ファイルのサイズと更新日時を照合。PROGRESS.md から移動。git diff --check 成功。残作業なし。

## サンプル検索 Phase 4 実装・設置完了

- 目的・完了条件：索引パスまたは試聴番号から元の素材を特定し、Sampler と Drum Machine に読み込み、誤操作防止・入力検証・拡張ビルドを確認する。
- 着手：Phase 3 完了記録と作業差分を確認。既存の素材操作を調査。
- SampleIndex、SampleAuditionBatch、SampleLoadTool、McpServerManager に元素材解決・試聴時の変更検知・引数検証を追加。BitwigDrumPadSample、BitwigApiFacade、BitwigDrumPads、DrumMachineRequest に名前照合・上書き防止・事前確認を追加。ビルド開始。
- 既存75テストと拡張ビルド成功。SampleLoadToolTest、SampleDestinationTest、SampleAuditionBatchTest に経路、誤入力、試聴後変更、プロジェクト・トラック不一致、パッド上書き拒否を追加。
- 追加テストで macOS の一時ディレクトリの別名を含む manifest_path を拒否する問題を検出。出力ルートを実パスに解決し、その下のリンク・階層逸脱は拒否するよう修正。再検証。
- JDK 21 の ./gradlew --settings-file local.settings.gradle.kts --offline test bwextension は全80件成功。前回実機生成した試聴2組8区間で番号と元パスの一致を確認。旧版を保管して設置予定。
- bitwig-mcp/README.md と tools/SAMPLE_SEARCH.md、ツール知見を更新。JSON 例と git diff --check 成功。設置前のバックアップは before-sample-phase4-20261226-160014.backup。cmp でビルド版との一致を確認。稼働版の list にはまだ sample_load がない。実機確認は PROGRESS.md に残す。

## サンプル検索 Phase 4 実機確認（完了）

- 再起動後に cmp と付属 CLI の list --schema で sample_load の反映を確認。project_manage new/save_as で一時フォルダに検証プロジェクトを用意。project_snapshot、list_tracks、device_chain_list で対象を確認。utility_device と drum_machine でテスト用デバイスを用意。
- sample_load の dry_run 後、試聴1番と絶対パスからメインの Sampler と空パッド36へ同じ素材をロード。占有済みの3経路、プロジェクト名とトラック名の不一致は拒否。replace=true で試聴2番へ差し替え。device_manage resource_status と drum_pad_sample で参照を再確認。設定8項目は一致、再生とループの終端は新しい素材の長さに追従。
- 検証プロジェクトのみ保存し、元のプロジェクトとエンジンを再度アクティブにした。起動ログに CoreMIDI -304 があり外部機器は未検証。PROGRESS.md から完了記録を移動、ツール知見を更新。git diff --check 成功。Phase 4 の残作業なし。

### 検索結果の評価方法の検討

- 完了。試聴から評価までの手数と実装負担を比較。git status --short、git diff --stat、rg で README、両 AuditionBatch、X-TOUCH MINI の通知処理を照合。両方の区間情報を再利用し、評価入力と曲中試聴を分ける案を提示。
- 変更は PROGRESS.md から .agents/old/progress.md への記録移動のみ。設計相談のため実装・実機検証なし。残作業・障害なし。実装時は試聴区間と評価対象の照合から開始。

### 評価モードの操作設計

- 完了。git status --short と rg で X-TOUCH MINI の README、スクリプトを照合し、ALT + 4 押し込みの予約枠とブラウザ優先を確認。パネル応答後の切り替えと終了時の復帰を提案。変更は PROGRESS.md から本ファイルへの記録移動のみ。相談の残作業・障害なし。実装時は双方向通信と復帰を実機で検証する。

### X-TOUCH MINI Companion 初版

- 完了条件の SwiftPM 常駐パネル、両試聴 manifest 対応、上段8切替と LED 返信を実装。変更は X-TOUCH MINI Companion/、x-touch-mini/script/XToutchMini.control.js、両 README とルート README。既存の導入版に固有の変更があるため実ファイルは変更せず dist に統合コピーを作成。
- 最終整理でボタンと点灯条件を集約し xcrun swift-format で整形。./swift-local test 2件、./build.sh、codesign --verify --strict、node --check、node Tests/controller.cjs（標準・統合版）、python3 Tests/loopback.py、git diff --check 成功。Core Audio と dSYM はサンドボックス外で検証。実機テストは PROGRESS.md 参照。コミットなし。

### X-TOUCH MINI Companion の導入確認

- 完了。現行版の退避、ノート編集を維持した統合、アプリ待受を確認。バックアップと HEAD と作業ツリー版の git merge-file -p は競合なし。cmp で再現結果・dist・導入済みファイルが一致したため再上書きなし。最終点検で重複なし、node --check と node Tests/controller.cjs を再実行して成功。lsof で 127.0.0.1:61178 の Companion 待受を確認。実機確認は PROGRESS.md に継続。

### Super Saw の試行

- 完了。project_snapshot と get_device_details で対象を照合し、device_preset_save で元の音源をローカル退避後に replace_preset。音源とトラック名の自動更新、arrangement_get_note_clips でクリップ参照・32音・8拍の維持、140 BPM、Companion の比較3件の manifest 設定を確認。プロジェクト保存なし。残作業・障害なし。

### Companion 評価の反映と採用音色の切替

- 完了。試聴 ID と評価を照合し、preset_rate の共通評価3件を history で再確認。適合度は理由欄に保存。device_manage 後に get_device_details、arrangement_get_note_clips、project_snapshot で採用音源、同一クリップ、テンポを確認。プロジェクト保存なし。変更はローカル評価DBと開いた音源。残作業・障害なし。

### Synth の区間バウンスと MIDI 配置の検証

- 完了。arrangement_export_audio の stems で一時 WAV 作成。NeuralNote CLI synth_lead と MIDI 終端検査、device_chain_list で配置先照合、arrangement_import_midi_notes と arrangement_get_note_clips で指定8小節・全291音の一致を確認。project_snapshot でテンポ不変。変更は一時素材と未保存の新規クリップのみ。ユーザー指定で保存なし。残作業・障害なし。

### バウンス・採譜・配置 MCP の実装と導入

- arrangement_transcribe_to_midi を追加。bitwig-mcp の TranscriptionRequest、TranscriptionTool、BitwigTranscription、登録・コントローラ・既存の書き出し/配置/テンポ取得、Java 試験、tools/bitwig-mcp.py、README を更新。付属 CLI のタイムアウト分岐3通りを確認。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension が成功（全87件）。一時 WAV をビルドした Java の処理から実 NeuralNote CLI に渡し291音と終端を再現。旧拡張を退避し、配布先と cmp 一致、CLI リンクの instruments も成功。プロジェクトは変更せず。再起動後の実機検証は PROGRESS.md に継続。

### Hook の音色選定

- 完了。device_preset_save で退避、試聴音響値と同じ MIDI による3候補の差分書き出しを比較。device_manage で選定音源を配置。device_chain_list、get_track_details、arrangement_get_note_clips で音色、ミュート復帰、ソロとノート維持を確認。曲は未保存。残作業なし。

### コード向け Super Saw の比較

- 完了。ローカル試聴音の帯域、広がり、余韻と preset_search のタグで8候補を選定。preset_audition_batch で音量を揃え、defaults read と manifest の一致で Companion の読み込みを確認。プロジェクト・評価履歴の変更なし。残作業なし。

### 評価パネルのドラッグ移動

- 完了。Companion の App.swift、Panel.swift、PanelTests.swift、README を更新。./swift-local test 全3件成功、./build.sh と署名検証成功。再起動後に8候補の復元と待受、三本線のドラッグで保存座標が左30・下15ポイント動くことを確認。残作業なし。

### Companion から Bitwig への反映

- 実装・更新完了。App.swift、Panel.swift、Review.swift、BitwigLoad.swift、README、試験2ファイルを変更。./swift-local test 全4件成功、release の署名と再起動後の評価ファイル一致を確認。実パネルで選択トラックと置換内容を表示し、試聴に戻る動作まで確認。プロジェクト変更を伴う確定は未実行。

## Companion 評価の自動同期（完了）

- 目的・完了条件：明示されたプリセット評価をローカルMCPに自動反映し、重複・取消・未接続時の再試行を検証。
- 11件中共通評価3件。ユーザー指定で残り8件も取り込む。61169 は接続拒否。既存分はビルド済みMCPの PresetRatings.save で処理し、以後は preset_rate に送る。Bitwig は起動・再起動しない。
- ビルド済み JAR と JDK 21 で .build/once.py を実行。8件を一括登録し共通評価全11件を照合、既存3件不変。
- App.swift / Panel.swift / RatingSync.swift と RatingSyncTests.swift を追加・更新。初回ビルドの MainActor と Combine のエラーを修正。./swift-local test 6件成功。
- .build/http.py の隔離試験で仮ホームの音源参照が解決できず、テスト用の索引コピーと実際のライブラリパスを分離。ローカル別ポートのMCP SDK + PresetRateTool.run へSwiftから同一評価2回と取消を送信し、テストDBは adopted と clear 各1件。
- Companion README.md に操作方法を追記。./swift-local build -c release、codesign --verify --strict 成功。旧版を .build/pre-sync-64277.app に退避して dist の新版だけを再起動。61178 LISTEN、ratings.json 変更なし、sync-state.json と全11件一致。Bitwig本体のMCPは停止中で実セッションへの新規送信は未実施。残作業・障害なし。次の評価時は上部の同期表示と preset_rate の history で確認できる。

## KORG M1 検索可否（完了）

- 稼働版 preset_search は KORG M1 を拒否。python3 とメモリ内 SQLite で全区間の名前・位置を照合。Program 3650行（異なる名前1564）、Combi 2500行（同1529）。piano 部分一致153行と98行。障害なし。PROGRESS.md から本履歴へ移動し .agents/bitwig-mcp.md に手順を記録。導入時は画面でカード・番号・重複・分類を照合し NativeIndex に追加。試聴と読み込みは未検証。

## 採譜 MCP の実機検証と Companion の照合（完了）

- 以前保留した一括採譜の実機検証をユーザー依頼で実施。bitwig-mcp/tools/bitwig-mcp.py list と project_snapshot で確認し、別の新規タブで合成音を使用。140 BPM 4/4 で Audio 2 の5〜6小節を arrangement_transcribe_to_midi で Inst 1 に配置。verified=true、24 bit 44.1 kHz 151200フレーム、左チャンネルと入力の相関1。NeuralNote CLI は Metal で実行。
- arrangement_get_note_clips detail=notes の16〜24拍のクリップで、MIDIファイルと4音すべての音高・開始・長さ・ベロシティが一致。最後の音は採譜時点で22/960拍。重複実行は INVALID_PARAMETER、再取得で既存ノート不変、音声クリップ1件のまま。テスト終了後はユーザー指定により New 2 のまま。制作曲への編集・保存なし。
- Companion の Swift 同期判定に実機の preset_rate history のみを許可して全11件一致。実DBにテスト評価は追加せず、書き込みは先の隔離試験で確認。変更は進捗と .agents/bitwig-mcp.md、.agents/macos.md。実機採譜の残作業なし。

## KORG M1 音色名検索の実装と導入

- M1Catalog、NativeIndex、PresetIndex、PresetSearch、PresetLibraryTool、preset-language.json、NativeIndexTest と bitwig-mcp/README.md を更新。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension で88件成功。git diff --check 成功。
- 拡張と索引を .before-m1-20261226-174216.backup に退避し、実ファイルから生成した M1 の2ルート6150行だけを既存DBに追加。quick_check ok、cmp 一致。導入版の独立 Java で実索引の音色名・種別を照合。起動中の旧版は INVALID_PARAMETER のため再起動後の実機確認を PROGRESS.md に残す。

## KORG M1 再起動後の実機確認（完了）

- python3 tools/bitwig-mcp.py list --schema で m1 を確認。稼働版 preset_search の KORG M1 は6150件、Program 3650件、Combination 2500件。M1HousePiano は Program、FilmScore は Combination 各1件、piano 部分一致251件。PROGRESS.md から移動。索引の再更新不要。残作業・障害なし。

## M1 自動読み込み・試聴検証（完了）

- /tmp/korg-test.VT3eFB の probe.mm、play.mm を clang++ -std=c++17 -framework Cocoa でビルド。独立 VST2 ホストで初期1件と自動切替3件の名前、SQLite 索引、非無音を確認。Python wave で KORG-M1-preview.wav を作成し ffmpeg デコード成功（16.25秒）。PROGRESS.md から移動、知見は .agents/bitwig-mcp.md。プロジェクト・索引変更なし。検証の残作業なし。全件対応時はライセンス状態、カードと同名枠の識別、Bitwig 連携の検証が必要。

## KORG M1 全カード試聴・音響解析（完了）

- 通常の macOS アプリ形式で両モードの発音継続を確認。実機の有効枠は Program 1750、Combination 1713。全6150行との対応は KORG-M1-coverage.csv に記録。選択枠を確認できない2687行は別の音色を割り当てず、既存索引のまま保持。
- 一時作業 /tmp/korg-test.VT3eFB/full の bash render.sh、follow.py と Analyze.java、Wait...... の長音再測定、python3 qa.py、python3 publish.py install、javarun Register publish.tsv publish、python3 verify.py、node check.js が成功。44.1 kHz 24 bit ステレオ全3463件、合計4593600308バイト、無音・SHA256重複・余韻上限到達なし。退避 before.db と照合して既存試聴14691件不変。Bitwig プロジェクトは未変更。
- ~/.bitwig-mcp/preset-previews/korg-m1-241-v1/ に WAV、index.html、解析CSV、対応表、manifest.json。実機 preset_search で has_preview=true が3463件、slow_attack と wide が395件、preset_preview get で M1HousePiano 成功。bitwig-mcp/README.md、知見、進捗を更新。全選択枠について残作業なし。

## M1 検索結果からの読み込み（実装・導入完了）

- M1Loads、PresetIndex、PresetSearch、BitwigPresetAudition、PresetLibraryTool、PresetLoadTool、McpServerManager、テスト2件と bitwig-mcp/README.md を更新。preset_load はプロジェクトと選択位置を確認し、既存音源は replace=true に限定。試聴一覧からは確認画面を経由する。
- /tmp/korg-test.VT3eFB/load で render.sh、pack.py、check.py。エディターなしの一時ホストで初回復元時に異常終了、表示初期化後は3463件の復元名・番号一致。テストの空トラック Inst 2 に M1 を挿入、device_manage と device_preset_save で M1HousePiano と Pankala の音色領域が一致。検証用デバイス削除後に元の空チェーンと名前を確認。既存の M1 は変更なし。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は90件合格。deploy.py でローカル保存版と対応表を配置。VerifyLoads は実索引の6150件のうち3463件で読み込み用パスと試聴IDの一致、node check.js で全リンクを検証。拡張と一覧を .before-m1-load-20261226-184408.backup に退避して導入、cmp と git diff --check 成功。起動中の旧拡張には preset_load 未反映。再起動後の確認は PROGRESS.md。

## M1 読み込みの再起動後確認（完了）

- 付属 CLI の list と /tmp/m1-live.k3Q2Yq の live.py、testload.py で検証。preset_search の loadable、preset_load の dry_run、試聴一覧の GET で挿入確認画面を確認。テストの Inst 1 で検索 ID から M1HousePiano を挿入、Pankala に置換。device_chain_list と device_preset_save でモード・音色領域（1869 / 15158 バイト）が元と一致。検証用デバイス削除後の空チェーン、選択・トランスポート一致。PROGRESS.md から移動、知見更新。残作業・障害なし。

## ギター間奏の採譜（完了）

- project_snapshot、arrangement_get_cue_markers、音声と配置先を確認。arrangement_transcribe_to_midi で Inst 6 の10〜17小節に新規配置。arrangement_get_note_clips の詳細で32拍・143音、Python 標準ライブラリで出力 MIDI と音程・開始・長さ・ベロシティが全件一致（960 PPQ）。プロジェクト未保存。進捗を移動。残作業・障害なし。

## 間奏の音色選定（完了）

- preset_search の4候補を試聴。preset_load の dry_run 後に Inst 6 に ZENOLOGY の 0197_Overdrive Gtr 1 を挿入。device_chain_list で先頭の音色、arrangement_get_note_clips で間奏32拍・143音の維持を確認。元のソロ設定は維持。未保存。残作業・障害なし。

## 間奏の音色評価パネル（完了）

- preset_search と preset_audition_batch で現音色を先頭に3音源8件を −22 LUFS で生成。open -a で Companion に manifest.json を渡し、SOUND REVIEW の候補8件と星ボタンを確認。評価・音色変更操作なし。残作業・障害なし。

## Companion の候補別 INSERT（完了）

- 各音色行から選択トラックへ挿入・置換し、失敗理由を表示する。既存の評価を維持し、テスト、ビルド、表示確認を行う。次は既存経路の確認。
- preset_load の dry_run で置換対象と対象不一致時の error.message を確認。各行は直接読み込み、既存の確認付き経路を維持。読み込み要求後はチェーンを照合する。
- Panel.swift、PresetInsert.swift、MCPSession.swift、RatingSync.swift を変更。./swift-local test はビルド後、制限環境の PanelTests で signal 6。通常環境で再検証する。
- 通常環境 ./swift-local test 9件合格。/tmp/XTCheckInsert で実機の8件とも dry_run 成功（書き込みなし）。README.md と PresetInsertTests.swift を追加更新。最終見直しで通信共通化と確認不能時の再試行案内を確認、再検証して配布版を更新する。
- 最終 ./swift-local test 9件合格、./swift-local build -c release と codesign --verify --strict 成功。旧版は dist/Update/insert.RftBxs/previous.backup。再起動後に8行の INSERT と既存の星評価を確認。実曲への置換は未実施、挿入・置換・拒否・結果不一致は模擬テスト。残作業・障害なし。

## 評価モードの上段1に INSERT（完了）

- 星はノブ3限定、上段1を現在候補の INSERT、2〜5を未割当とし、LED・表示・テストと更新版を確認する。
- 導入版と標準 JS の差分を照合。両方が note 89 を転送し返信9項目目の1で上段1を点灯するため、導入版は維持し Companion 側で操作と LED を変更。
- Review、Panel、Bridge、ReviewTests、controller.cjs と両 README 更新。./swift-local test 10件と標準・導入版の node Tests/controller.cjs 通過。最終見直しで INSERT のノート番号とプリセット判定を集約、再テストと配布版更新へ。
- 最終 node --check、両版 controller.cjs、Swift 10件、release ビルドと署名検証成功。旧版 dist/Update/knob.3rWaqu/previous.backup。再起動後、上段 INSERT と星ボタンの削除、8候補の評価保持を画面確認。実機は既存の確認項目を参照。

## ギター風スーパーソーの選定（完了）

- Inst 6 向けに評価を照合し、候補を選び評価パネルの表示を確認する。音源は維持。
- preset_rate 履歴と preset_search から23件試聴、8件を preset_audition_batch で生成。選択トラックを確認、次は dry_run と表示確認。
- Companion の .build/CheckSaw で全件 dry_run 成功。open -a 後に SOUND REVIEW で8件の順番を照合。音源変更なし。残作業・障害なし。

## 評価モードの並びとトランスポート（完了）

- ノブ1〜5と上段1〜4を指定順に変更。評価の反復・再生・停止を外し、再生・停止で Bitwig を操作できることを模擬確認し導入する。
- cmp で導入版は dist/XToutchMini.control.js と一致。標準版と評価部分は一致、個別のノート編集機能を保持する。下段6・7は通常の Bitwig 経路、反復・旧採否は無効化する。
- Review、Panel、Bridge、ReviewTests、controller.cjs、loopback.py と標準・配布 JS 変更。node Tests/controller.cjs 両版で停止・再生・採否 LED と旧割り当て無効を確認。導入差分は評価関連の5箇所のみ。
- Swift 10件合格。両 README を更新し未使用ボタン定義を集約、旧応答を受理しないテスト追加。node --check と controller.cjs 両版で再確認。次は配布版更新と画面確認。
- Swift 最終10件合格、release と署名検証成功。旧版2点を dist/Update/layout.PfPl0X に退避し導入、cmp と導入版 controller.cjs 成功。python3 Tests/loopback.py 成功、再表示後にノブ順と採否配置・音量60%を確認。実機操作は PROGRESS.md に継続。

## 好みノブの星表示（完了）

- 評価値を星の個数で表示し、未評価と1〜5個の表示を検証して反映する。
- Review.swift と Panel.swift の星記号生成を Rating.starSymbols に集約。ReviewTests.swift に未評価・全5段階の表示確認を追加。次はテストとリリースビルド。
- 最終見直しで一覧・ノブの共通表示を確認。./swift-local test 10件合格、release ビルドと署名検証成功。AppKit の11pt mediumで星5個は約57pt、欄83ptに収まる。旧版 dist/Update/stars.o7WiCA に退避後、更新版で一覧とノブの★★一致を確認。残作業・障害なし。

## 評価パネルのドラッグ領域・位置復元・単独操作表示（完了）

- 上部のボタン以外の余白・ラベルから移動でき、ボタンと候補操作は維持する。ヒットテストと導入確認を行う。
- 追加要件：移動位置を記憶し、再表示と再起動後に復元する。既存の ReviewPanel 保存名を引き継ぐ。
- 上部全幅を背景から判定する Panel.swift と PanelTests.swift で、端・余白・3ボタンの判定合格。App.swift の再表示時に既存保存名から位置を復元し、別名を使い再起動相当のテストを追加。
- 追加要件：単独操作時はヘッダー全体をグレー、接続時は緑。位置の復元テスト合格後、画面選択を AppKit の panel.screen に集約。README 更新、再検証する。
- 追加要件：単独操作時のノブもグレー。タイトルとリング・ハイライトの色を controllerAccent に集約。
- 実画面で単独時のグレーと上端からの移動を確認。同解像度2画面で保存値と復元先のずれを確認したため ReviewPanelOrigin にグローバル座標を保存するよう変更し全画面での復元テストを追加。
- 最終 ./swift-local test 10件合格、release と署名検証成功。旧版 dist/Update/header.rwXhrL に退避。上部余白から移動して再起動し、実ウィンドウと保存値の一致、単独時のグレー表示を確認。実機の接続確認は既存項目を参照。

## コード演奏可否の判定方法の調査（完了）

- 目的は実際の音源設定と間奏の必要発音数を比較すること。device_chain_list、plugin_parameters と arrangement_get_note_clips を読み取り、同時発音設定3に対して4〜5音の重複を確認。知見を .agents/bitwig-mcp.md に記録。設定変更なし。音声検証・自動分類は提案のみ。

## 8音源のコード適性判定（完了）

- 公開パラメーターから発音数・モノ・ポルタメントを判定し、根拠がない場合は不明とし評価パネルに表示する。実音源の情報と既存処理を照合する。
- /tmp/xtvoices で独立ホストを作成しVST3 7種、CLAP 2種の公開名、状態読み込みを確認。Serum 2 と Spire は Comp と Cont、Xpand!2 は Cont を復元。M1 は現行 VST3 に発音方式・ポルタメントが見当たらない。未確認を明示し、Avenger は PITCH ごと、Xpand!2 はパートごとに扱う。
- Tools/VoiceProbe.mm とビルド補助を作成。/tmp/xtvoices/check.py で8音源9形式すべて保存版の状態復元成功。M1 は該当項目なし。ZENOLOGY の現行保存版4219件で確認した共通値が0のため断定しない。Voicing.swift と VoiceProbe.swift で判定と読み取りを分離。
- KORG M1 2.4.1 の Program と Combination は圧縮された保存版の ASSIGN を抽出。全1750 Program と1713 Combination でモード位置を照合。Serum 2 は明記された PolyCount に対応。ZENOLOGY 2.0.9 の ZEN-Core 領域を調べ、/tmp/xtvoices/ztest.py と z2.py の合成2音で ID 40040 の切替による同時発音、40052・40068 による音程遷移を確認。Tools/StoredVoices.h に対応を追加。
- /tmp/xtvoices/verify.py で実音源12件を独立検証。Mono Synth と Piano Pad、ZENOLOGY の Mono／Poly、Sylenth1 の保存版と live 設定差を確認。候補に保存版の判定を表示、現在値では Bitwig MCP の読み取りのみを使う。既定の必要音数は今回の間奏に合わせ5音、可変。
- VoicingTests.swift 6件を含む16件合格。Swift の実機読み取りで Inst 6 は Poly 3、Porta Time 0。README と build.sh を更新。最終見直しで判定後のデバイス再確認とステージング先指定を追加し再検証。
- App.swift、Review.swift、Panel.swift に統合し ./swift-local test 16件成功、./build.sh と codesign --verify --deep --strict 成功。更新版の評価パネルで初回の1件タイムアウト後に発音判定を再実行し8件表示、現在値で Poly 3 と5音不足表示を確認。Bitwig への変更なし。残作業・ブロッカーなし。再検証時は README の SDK 設定でビルドし発音判定と現在値を照合する。

## INSERT のコード自動対応と見送り表示（完了）

- 初期 ON の切替を追加し、和音のある対象だけに公開設定の変更と再確認を行う。単音、OFF、取得不能、対象変更と成功の検証まで行う。
- 見送り行のグレー表示も実装する。実機で選択トラックの notes と plugin_parameters の display_values の応答形式を読み取り確認。
- Review、Panel、PresetInsert、VoiceProbe、Voicing、MCPSession、ChordControl、ChordTarget を更新。取得できた表示値だけを使用し、各書込前に再照合。見送りは再操作可能なグレー表示。
- Inst 6 の読み取り専用検証 .build/ChordCheck で5音とSerum 2の変更候補2件を確認。./swift-local test 22件成功。最終整理で取得関数、時間の判定、結果表示を分離し重複を削除。README に対象範囲と注意点を追記。再テストと署名検証を実施する。
- ChordTests、PresetInsertTests、ReviewTests を更新。整理後 ./swift-local test 22件成功、./build.sh と codesign --verify --strict --deep 成功。旧版を退避して更新版を起動。実画面で初期 ON → OFF → ON と見送りのグレー表示、保留の通常表示を確認。作業中のプロジェクトの変更を避けるため書き込みは模擬MCPで検証。残実装・ブロッカーなし。実機で書き込みを再確認する場合は検証用プロジェクトで和音と単音を用意し INSERT 後に現在値を確認する。

## INSERT 中のパネル全体のグレー表示（完了）

- 反映中の全体表示と操作抑止、成功・失敗時の復帰を検証し、更新版を起動する。
- Panel.swift で全体を無彩色・減光し進捗を表示。Review.swift と App.swift で評価操作と一覧差し替えを抑止。README と ReviewTests を更新した。
- 初回23件合格。模擬パネルをオフスクリーン描画すると色が残ったため、最終整理で個別の無効化を親に集約し、アクセント・星・判定の色も直接グレー指定。描画とテストを再実行。
- 再描画で全体がグレー、中央の進行表示が白になることを確認。./swift-local test 23件成功、./build.sh と codesign --verify --strict --deep 成功。旧版を退避し更新版を起動。Bitwigの制作プロジェクトは操作せず模擬INSERTで検証。残作業とブロッカーなし。再確認は ReviewTests と一時的な sendPreset の遅延で行う。

## SQLite 発音判定の保存と全件解析（完了）

- 保存版のモード・上限・グライド・版と更新情報を検索と評価で共有し、既存分を一括解析。再開と差分、未知の扱いを検証する。
- VoiceProbe に連続処理、VoiceCache と VoiceIndex と index-voices.py に版・サイズ・ナノ秒更新時刻付き保存と再開を実装。保存版18,154件の一括解析を開始。
- 評価パネルでID・試聴版・ファイル更新情報を照合してキャッシュ優先。PresetIndex、PresetVoicing、PresetSearch、PresetLibraryTool に voice_mode、min_voices、glide を追加し、ページ分割前にフィルター。
- 32件の独立起動比較で Avenger の未使用 PITCH が前の音色を引き継ぐことを確認。一括処理を止め、初期値復元と再比較後に Avenger を全件再解析する。
- Avenger の音源を都度作り直して連続4回と個別起動の全値一致を確認。誤判定の可能性がある行を旧版扱いにし、4並列で再開。
- 実一覧8件がSQLiteから6.4msで一致。更新前検索CLIのクラスロード差を解消し実索引で5音以上・グライドなし1,908件。Hive固有形式2,492件を独立読み取り照合し、既存IDのまま対象に追加。
- 修正版Avengerの独立比較13件一致。Hive固有形式2,492件保存完了。最終整理でワーカー再試行と分割を分離し、ビルド時の置換を原子的に変更。両README、単独検索CLI、VoiceCacheTests、PresetVoiceFilterTestを追加・更新しテストと署名を再検証。
- Swift 24件と Java 92件成功。./build.sh と署名検証、JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。SearchPresets.java 実索引で5音以上かつGlideなし3,268件、試聴条件追加1,908件、KORG M1混在79件。既存アプリと拡張を退避し差し替え、cmp 一致。Companion のみ再起動。
- 再起動後のパネルに8候補の設定表示を確認。/tmp/xtvoices/audit.py で途中の20,296件の検索ID・パス・更新情報・M1保存版照合に問題なし、PRAGMA quick_check OK。Avenger 完了後に総数と全件再利用を確認する。
- Tools/index-voices.py 完了。Bitwig 保存版18,154件と Hive .h2p 2,492件。再実行は20,646件すべてcached。audit.py で全件照合、ID・パス・更新情報・M1ハッシュ・設定値の不整合0、PRAGMA integrity_check は ok。poly 13,646、mono 5,107、mixed 108、unknown 1,785（Avenger 1,674とZENOLOGY 111）。制作プロジェクト変更なし。残実装・ブロッカーなし。実機MCPの新条件はBitwig次回起動後に確認する。

### サンプル・ループの評価と INSERT 仕様案

- 完了。X-TOUCH MINI Companion/SAMPLE_INSERT.md に操作、保存、宛先確認、MCP の追加要件と受け入れ条件を整理し、同 README.md からリンクした。確認済みの一覧項目を .agents/macos.md に追記。
- Review.swift、SampleAuditionBatch、SampleIndex、ArrangementAudioTool と照合。最終見直しで宛先の再確認条件を明確化。Python で両文書のリンクと新規文書の行末空白、git diff --check を確認。設計のみで残作業・障害なし。実装時は一覧の属性追加と宛先の再検証から開始する。

### 波形ドラッグとデバイス限定 INSERT の仕様改訂

- 完了。X-TOUCH MINI Companion/SAMPLE_INSERT.md を更新し、波形クリック、原音のドラッグ配置、Sampler と Drum Machine の宛先固定と連続置換を定義。Panel.swift と SAMPLE_SEARCH.md を照合し、最終見直しで抜粋表示と空パッド反映後の確認を整理。Python でリンク・行末空白・対象3種・自動配置削除を検査し git diff --check 成功。仕様作業の残件・障害なし。実装時は macOS から Bitwig へのファイルドロップを実機検証する。

### サンプルの再生時間表示

- 完了。X-TOUCH MINI Companion/SAMPLE_INSERT.md に一覧の原音全長と波形の経過・区間長、反復時の扱いを追記。Review.swift の再生フレーム計算と照合し、Python の抜粋例・リンク・空白検査と git diff --check 成功。仕様の残件・障害なし。実装時は再生位置と縦線の同期を確認する。

## 発音条件の実機検索確認（完了）

- 更新後の実機 preset_search に min_voices=5、glide=false、has_preview=true を指定。単独CLIと同じ1,908件を確認。

## MIDIに基づくプリセット候補の優先順位（完了）

- preset_search と preset_recommend で選択または指定トラックの和音・単音を判定。発音数とグライドを順位に反映し、単音と不明時の既存順位、絞り込み、ページング、実索引を検証する。
- 既存のピアノロール投影を共用し、PresetMidi・PresetMidiTarget と検索・推薦・自動試聴バッチに統合。明示IDや単音の順位は維持。対象トラックは選択位置または track_index。
- 既存テスト成功。ローカルMCPは接続拒否。選択・明示指定・空・単音・短い重なり・和音・未確定値・試聴バッチを合成データでテストし、取得済みの143音をローカル一時検証する。
- 97件成功。取得済みのInst 6の間奏143音で chords・必要5音、saw の試聴可476件は上位8件中3件から8件に改善。README を更新し、最終整理で推薦の並び順と判定を共用。再テストする。
- BitwigApiFacade、ArrangementController、McpServerManager、PresetIndex、PresetSearch、PresetRecommender、PresetAuditionBatch、各 MCP tool と README、PresetMidiTest、PresetRateToolTest を更新。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension で97件合格。旧拡張を退避し cmp 一致、起動後のMCPで3ツールのスキーマを確認。選択中と track_index=5 の両方で Inst 6 は chords、必要5音。検索 saw と推薦 EDM Pluck の上位8件ずつで midi_preferred=true。制作プロジェクト変更なし。残作業・ブロッカーなし。再確認は README の検索例と match_midi=false を比較する。

### サンプル評価パネル実装

- 完了。Companion の App、Review、Panel、SampleInsert、Waveform、SampleTests、README、SAMPLE_INSERT と MCP の SampleIndex、SampleAuditionBatch、SampleTargets、SampleLoadTool、DrumMachineRequest、BitwigApiFacade、BitwigDrumPadSample、BitwigSamplerSlices、ArrangementController、McpServerManager、テスト2本、README を変更。既存の MIDI 順位作業の差分は維持した。
- 最終整理で原音の利用可否、確認期限、停止ボタン、表示の条件を見直した。制限環境で AppKit テストが異常終了したため通常の Mac で ./swift-local test 27件、./build.sh、codesign --verify --strict 成功。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 99件、node --check、node Tests/controller.cjs、リンク・空白と git diff --check 成功。
- 拡張を退避し導入版と成果物の cmp 一致を確認。新規プロジェクトと合成 WAV で Sampler 読み込み・置換、Drum Machine パッド36の初回・置換、パネルの連続 INSERT、反復試聴、ドラッグ配置後の原音パスを確認した。テスト用プロジェクトは保存せず終了。Bitwig 再起動後に元のプロジェクトとエンジン稼働を確認。テスト素材2件と専用フォルダの登録は解除し、元の試聴一覧で Companion 更新版を起動した。実装の残件・障害なし。実機コントローラー操作は PROGRESS.md の共通確認項目を参照。

### EDM キックの候補追加

- 完了。MCP の device_chain_list、arrangement_get_note_clips、sample_targets で空の音源と既存クリップを確認。ローカル索引から1拍以内の8件で sample_audition_batch を生成し、drum_machine と sample_load の検証・実行で36〜43に追加した。8件の原音パスと Sampler、ノート数の維持、Companion の一覧を確認。制作プロジェクトの自動保存なし。コード変更・残件・障害なし。

### INSERT の LED、サンプル単体再生・停止、Sampler 直接読込と行背景の波形

- 完了。Companion の App、Bridge、Review、InsertLight、SampleInsert、Panel、Waveform、ReviewTests、SampleTests、controller.cjs、SAMPLE_INSERT と両 README、XToutchMini.control.js を更新。上段1だけを未適用で2秒周期点滅、上段6・7はサンプル単体再生・停止。選択行に再生位置と範囲を重ねる。
- 指定された Drum Machine の8素材と構成を照合後、device_manage で除去。utility_device、sample_load で Sampler に候補1を挿入し sample_targets で一致を確認。プロジェクトの保存は未実施。
- 最終整理で起動時の二重復元を防ぎ、表示の振幅と行の高さを調整。./swift-local test 29件、./build.sh、codesign --verify --strict、標準・導入版の node --check と node Tests/controller.cjs、git diff --check が成功。導入版は退避し独自のノート操作を維持。アプリを更新し実画面で760×531 pt、各行の波形と1番の適用色を確認。実機接続中の模擬接続は省略。実機 LED と押下の確認は PROGRESS.md の共通確認に残す。

### Companion の保留行グレー表示

- 完了。Review.swift の Rating.dimsRow に保留・見送りの表示条件を集約。Panel.swift、Waveform.swift、README、ReviewTests.swift を更新。最終見直しで選択行、星、波形も共通条件に統一。./swift-local test 29件、./build.sh、codesign --verify --strict、git diff --check 成功。再起動後の保存済み一覧で選択・非選択の保留行と見送り行を目視確認。残件・障害なし。

### 採用と保留の行色

- 完了。Companion の Review.swift、Panel.swift、ReviewTests.swift、README を変更。採用だけ淡いミントの背景・枠・採否表示を加え、見送りだけグレー化。保留は通常色。最終確認で選択表示との重なりを点検。./swift-local test 29件、./build.sh、codesign --verify --strict、git diff --check 成功。更新版を起動して保存済みの保留・見送りを確認。残件・障害なし。

### 評価・調整ノブの色分け

- 完了。Companion の Panel.swift と README を更新。ノブ2～4は黄緑寄りの黄色、5～8は青緑寄りの青。最終見直しでリング、数字、操作時の背景に同じ色を使用。./swift-local test 29件、./build.sh、codesign --verify --strict、git diff --check 成功。更新版を起動し、値ゼロの下地と候補ノブを含め実画面を確認。残件・障害なし。

### ノブの左ドラッグ操作

- 完了。Companion の Panel.swift、PanelTests.swift、README を更新。＋／−を削除し上下左右でノブを調整。最終見直しで左ボタンを離した位置も差分計算に反映。./swift-local test 30件、./build.sh、codesign --verify --strict、git diff --check 成功。更新後の760×510 ptのパネルで音量を上・左・下・右に各20 pt動かし60→70→60→50→60%を確認。残件・障害なし。

### 候補リストのイージング

- 完了。Companion の Panel.swift で選択時の scrollTo に0.22秒の easeOut を適用。視差効果を減らす設定では即時移動。最終確認で合成16件の一時テストを使い連続移動時の減速と末尾への到達を確認し、一時コードを除去。./swift-local test 30件、./build.sh、codesign --verify --strict、git diff --check 成功。更新版を起動済み。残件・障害なし。

### 評価の星とノブの発光

- 完了。Companion の Review.swift、Panel.swift、RatingGlow.swift、RatingFeedbackTests.swift、README を更新。増えた星と一致・理想的の判定を個別に管理。./swift-local test 33件、./build.sh、codesign --verify --strict、git diff --check 成功。最終確認で合成データの描画を比較し、4つ目だけ拡大、ノブ3・4の同時発光、終了時の復帰を確認。検証専用コードは除去し更新版を起動済み。残件・障害なし。

## 評価パネル下段の反復・非表示（実装完了）

- Companion の Review・Panel・Waveform・Bridge、標準版と導入版 XToutchMini.control.js、双方の README と SAMPLE_INSERT、ReviewTests・RatingFeedbackTests・controller.cjs・loopback.py を更新。下段1が反復、3が見送り非表示（一覧読込時オン）、4は未割当。元番号を保持して候補移動・A/B・全件非表示を処理。
- ./swift-local test 34件成功、./build.sh、codesign --verify --strict 成功。node --check、node Tests/controller.cjs 標準版と導入版成功。導入版の独自処理を維持し XToutchMini.before-lower-20261227-010236.backup を保存。Companion 再起動後にキック4件表示と非表示点灯を画面確認。python3 Tests/loopback.py で下段1・3の応答を確認。ブロッカーなし。実機確認は PROGRESS.md に継続。

## 評価ノブの明度（完了）

- Companion の Panel.swift、Review.swift、PanelTests.swift、README.md を更新。好み6段階、適合度4段階、理由2段階で黄色の明度を変更。最終整理で理想的の判定を発光と共通化。
- ./swift-local test 35件と ./build.sh が整理前後とも成功。git diff --check、codesign --verify --strict 成功。再起動後に★4・一致・短すぎの明度差を画面で確認。残作業・障害なし。

## 検索と試聴の高速化（実装・単体検証・導入完了）

- 目的は検索と試聴準備の待ち時間を測り、遅い箇所を改善して同条件の速度と出力を比較すること。稼働 MCP の初回調査（付属 CLI の tools/call 3回中央値、各10件）は kick 検索17ms、Pluck 検索467ms、EDM Pluck 推薦450ms、サンプル試聴383ms、プリセット試聴462ms。
- bitwig-mcp の PresetIndex、NativeIndex、PreviewStore、McpServerManager、PresetSearch、PresetSimilarity、PresetAuditionBatch で起動時先読み・索引再利用・対象の絞り込み後の再検証を実装。SampleAuditionBatch で重複を除いて最大4並列。NativeIndexTest に外部更新・移動・復帰を追加。tools/bitwig-mcp.py と README に --open-companion を追加。最終整理で確認処理を共通化し、CLI 出力の重複を削除。
- JDK21 の一時ハーネス Bench77 で旧版と新版の拡張を同一ライブラリで比較。各 JVM の初回を除く3回の中央値（ms）は Pluck 検索489→89、EDM Pluck 推薦429→182、プリセット試聴491→121、kick 検索10→10、サンプル試聴356→133。検索結果ハッシュと両 WAV の SHA-256 先頭16桁が各回一致。Codex 応答・画面表示は対象外。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は100件合格。旧版と変更クラスを照合し、before-search-speed バックアップ後にインストールして cmp 一致。両 CLI バッチで10件の結果、実ファイル、open の引数（起動はモック）、不正パス拒否を確認。git diff --check 成功。再起動後の実機確認は PROGRESS.md。

## 検索と試聴の高速化の実機確認（完了）

- 再起動後に導入版を cmp で照合し、付属 CLI の list で対象5ツールを確認。python3 /tmp/bwperf77.py 4 の各10件で初回と続く3回中央値（ms）は kick 検索75/12、Pluck 検索246/98、EDM Pluck 推薦703/192、サンプル試聴276/143、プリセット試聴432/128。両 WAV の SHA-256 先頭16桁は変更前と全回一致。
- 一時検証用 /tmp/verify77panel test で両バッチを --open-companion 付きで実行。開始から manifest 設定一致と画面上のパネル確認まで各1回でサンプル538ms、プリセット619ms。非表示からの表示と一覧切替、元の一覧への復元を確認。表示状態で終了。Codex 応答は含まない。
- PROGRESS.md と .agents/bitwig-mcp.md、完了履歴のみ更新。実装変更なし。git diff --check 成功。残作業なし。

## 制作モードと開発モード（完了）

- AGENTS.md で依頼別の自動選択と制作時の最短手順を定義し、開発の進捗・検証手順を維持。README.md と .agents/bitwig-mcp.md にルートの audition の利用方法を記録。
- 既存 CLI の MCP 接続と Companion 起動を再利用。最終整理で共通指示を集約しバッチ引数を分離。python3 /tmp/test77audition.py で実機の kick、Kawaii Future Bass Pluck、明るいパッドについて各5件の検索のみと試聴生成を再検証。起動のみモックにして生成一覧と起動引数、検索時の非起動を照合。./audition sample kick --search-only の既定10件、-n 0 拒否、git diff --check 成功。残作業なし。

## 楽曲ジャンルと検索基準の明文化
- 進行中。指定スタイルを AGENTS.md に追記し、検索方針と原文の一致を確認する。
- 完了。AGENTS.md に音色別の検索基準を追加し、生成時のスタイル原文の完全一致と知見欄の参照を確認。

## 歌詞とボーカル方針の保存
- 目的・完了条件：歌詞全文を保存し、AGENTS.md の参照と歌入りの扱いを確認する。
- 完了。vocals/パンピー最強説♡.txt の全12区間を確認し、既存歌詞を変更・複製せず AGENTS.md から参照。歌入りの検索方針とリンク先を確認した。

## プリセット評価欄の表示切替

- 完了。Companion の Panel.swift に評価表示の切替と設定保存を追加。全件見送り時にも操作でき、サンプルは対象外。README.md、PanelTests.swift、.agents/macos.md を更新。
- 最終整理で再生ラベルと下段ノートを共用。./swift-local test は整理前後とも36件成功。再表示時の星、設定復元、NSHostingView のサイズを確認。./build.sh で dist のアプリを更新し署名検証成功。git diff --check 成功。実機操作未確認。残作業・障害なし。

## Synthesizer V 2 歌詞入力の調査

- 完了。MCP の転送範囲と省力化案を調査し .agents/midi-copy.md に記録。rg で MidiCopy と受信処理を確認し、cmp で導入済み JS 2本の一致を確認。公式マニュアルで一括入力を照合。実機編集・機能変更なし。残作業・障害なし。

## SV2 直接送信の検討

- 調査完了。公式仕様、PlistBuddy で通常 VST3 2.3.1、rg で転送元を照合。node vm で PasteBitwigMidi.js に合成データを埋め込み、モックで歌詞2組・音程・位置・長さ・グループ位置の検証に成功。.agents/midi-copy.md に記録。実装変更なし。実装時は Lua のファイル往復・非表示時動作か動的 JS 再読込を実機で検証する。

## SV2 同位置転送の実機検証

- 完了。arrangement_get_note_clips と clip_attributes で照合、node --check、モックの再送拒否、swiftc、Swift 補助ツールと一時 JS で転送。SV2 内の新規グループを読み戻し全69件の音程・位置・長さ一致。一時 JS は cmp 後に scripts から撤去し再スキャン。保存なし。知見は .agents/midi-copy.md と .agents/macos.md。残作業・障害なし。

## SV2 の GUI 操作省略の調査

- 完了。公式 SV と SidePanelSection の仕様、既存 Lua 連携例を照合し .agents/midi-copy.md に記録。初回自動起動と非表示時動作は保証未確認。実機・実装変更なし。調査の残件なし。

## SV2 常駐 Lua 転送

- 完了。midi-copy/ の synthv/BitwigReceiver.lua、bridge/sv2.py、tests/test_sv2.py、README.md、.agents/midi-copy.md を更新。既存 MCP のノート取得と属性照合を使用。luac -p、python3 -m unittest discover -s tests -v 全15件通過。
- install 後 Swift 補助ツールで一度起動し対象 SV2 画面を閉じた。ping、probe で69件の追加・全件読戻し・試験分撤去を2回確認、既存位置は重複拒否。最終 ping でグループ・ライブラリとも元の2件。保存なし。受信は稼働中。再起動時は README の起動手順を使用。残作業・障害なし。

## SV2 A2 歌詞転送

- 完了。luac -p、Swift 補助ツールと一時 Lua で読取・転送・照合。72件から同一開始拍の68件へ対応付け、4音を直前と結合。連結歌詞一致・他属性不変。臨時スクリプト撤去、既存受信の ping 成功。保存なし。残作業なし。

## SV2 歌詞 MCP

- 完了。SynthVTool.java、SynthVToolTest.java、McpServerManager.java、BitwigReceiver.lua、sv2.py、両 README・開発ガイドを更新。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 120件、python3 -m unittest discover -s tests -v 15件、luac -p、git diff --check 成功。旧版退避・導入・cmp、許可済みの保存と再起動後に CLI list で4件確認。
- 通常 VST3 2台の画面を閉じて list・get_notes、コピーのプレビュー、set_lyrics の1件変更と確認、copy_lyrics の結合4件・転送68件・変更1件、再読取で元と一致。検証後の保存なし。両セッション稼働中。再起動時は README の手順で受信を再開。残作業・障害なし。

## SidePanelSection 起動検証

- 完了。一時 Lua に読み込み・初期化・受信開始の記録を追加し luac -p 後、検証コピー2件でエンジン切替。スクリプトパネル非表示→表示→表示（追加の遅延処理なし）→非表示の順に synthv_list 応答0/3/3/0。表示時はエディターを開かず3台の get_notes 成功。非表示時はエディターを開くだけでは起動せずパネル表示で起動。検証用 Lua とセッション撤去、元プロジェクト・通常受信2件を復旧。製品コード変更なし。残作業なし。

## SV2 自動起動正式対応

- 完了。midi-copy の BitwigReceiver.lua、bridge/sv2.py、tests/test_sv2.py、docs/manual-test.md と両 README、開発ガイドを更新。install で既存版を退避後に自動版と手動版を導入。luac -p、python3 -m unittest discover -s tests -v 全16件、git diff --check 成功。
- macOS 通常 VST3 2.3.1 で自動→手動の二重起動防止と停止後の手動再開を確認。検証用プロジェクトで3台が自動応答。対象 ID 照合後、両画面を閉じて set_lyrics、copy_lyrics（72→68、結合4、変更68）、get_notes で3台の前後一致。検証コピーは保存せず終了。元プロジェクトでエンジン稼働と3台の自動応答を再確認。パネル表示オン、エディターは閉じた。残作業なし。

## SV2 接続先とトラック名の照合検討

- 調査完了。公式 API、ローカル Channel.html と SelectedPresetTarget、MCP list_tracks・device_chain_list・plugin_parameters・synthv_list・get_notes を照合。3台のセッション継続、2台の対象範囲完全一致と番号差を確認。両開発ガイドを更新。初回対応付け＋channelId と ScriptData の保存案。実装・プロジェクト変更なし。採用時は再起動・複製・改名の検証が必要。

## SV2 チャンネル UUID 登録

- 目的：channelId と SV2 の ScriptData を連携し、指定3台を登録、保存・再読み込み後にエディター非表示で UUID・接続先・内容を確認する。
- project_snapshot、synthv_list と get_notes で対象3台を確認。保存ファイルと比較用データをローカル退避。初回登録のみ画面で照合し、再読込後は MCP のみにする。
- trackBank の channelId 観測、synthv_bind、list の名前解決と重複拒否、Lua の ScriptData 書き込み・照合、名前指定テストを追加。JDK21 テスト開始。
- Java 121件、Python 16件、luac、git diff --check 成功。現在の編集を保存・退避。新拡張と Lua を導入して再起動へ。
- 初回のみ3台の Editor 名とパネル ID を照合。登録前後の UUID 3件が一意で bound。project_save 実行。再起動で接続 ID 変更と永続化を確認する。
- VST3 状態の projectPath を読み取り、2台が同じ外部 .svp を参照していると判明。元の2ファイルも退避。個別保存後に Bitwig を保存して再検証する。
- 外部参照を上書きせず3台をホスト内保存に変更。保存された各 VST3 state の UUID を直接照合。
- 完了。Bitwig 再起動後、SV2 画面なしで synthv_list が3台とも新規 session・元の channel_id・bound。synthv_get_notes の名前指定で全3台の範囲内データ一致。synthv_copy_lyrics 名前指定のプレビューも差分なし。元の外部ファイルは cmp で一致。
- BitwigApiFacade、McpServerManager、SynthVTool とテスト、BitwigReceiver.lua、両 README、manual-test と知見を更新。git diff --check 成功。残作業なし。
## Melodyne のクリップ編集
- 進行中。Bitwig 6.2 で割り当て後の編集画面の開き方を公式資料で確認し案内する。
- 完了。公式 6.2 Beta 1 リリースノートで Show Plug-in Window の3か所と Alt クリックを確認し AGENTS.md に追記。実機操作なし。
## ARA の編集範囲
- 完了。公式 6.2 ARA Clip Arranger で音程編集とクリップ操作の分担、ノート変換を確認し AGENTS.md に記録。
## Melodyne 発音位置
- 完了。Celemony の公式マニュアルで essential のメインツールの領域と操作を確認し AGENTS.md に記録。
## Melodyne ツールバー確認
- 完了。公式資料で開始方向とタイムツールを確認。画像のみでは移動できない原因は未特定。
## Melodyne 連結音の境界
- 完了。公式資料で連結音の伸縮と独立移動の条件を照合し AGENTS.md に記録。
## essential の連結音
- 完了。Celemony の essential メインツール解説で左端の移動と隣接音の連動伸縮を確認。
## ARA のバウンス
- 完了。公式の ARA クリップ処理と Pre-FX の置換仕様を照合。Melodyne の実機バウンスは未実施。
## Beta 3 の ARA 反映
- 完了。ユーザー報告を AGENTS.md に追記。公式の別トラック録音手順を確認。Beta 3 の原因・修正情報・実機の出力は未確認。
## ARA バウンス後の再生不能の公開報告
- 完了。Beta 3 の変更履歴転載で #9036 等を確認。検索範囲で同一症状の公開報告は未発見。公式のベータ報告先を確認。
## Beta 3 通常バウンスとの比較
- 完了。通常の Bounce では問題が見られないとのユーザー報告を AGENTS.md に反映して照合。独立した実機検証は未実施。
## B2 Piano1 → テトA
- 目的・完了条件：52〜56のMIDIを同位置にコピーし、内容を照合する。配置を確認中。
- Piano1 B2 は204〜223.971875拍、40音。synthv_list が空のため受信状態を確認する。
- テトA の Synthesizer V エディターを開いて受信再確認。
- テトA の受信パネルで Connected を確認。既存ノートとの重複を確認して転送。
- 初回送信前に終端の丸め差（約0.00000019拍）で停止。開始・名前・非ループ・オフセット0一致。終端の精度を揃えて再実行。
- 204拍へ送信成功。受信側 verified=40。
- 完了：テトAの空き区間にB2を追加。コピー側のみ6音の重複末尾を短縮。独立した synthv_get_notes で全40音の音程・開始・調整後の長さ一致。歌詞la、未保存。
## B2 Piano2 → テトB
- 目的・完了条件：Piano2の52〜56小節をテトBへ同位置で転送し、全音を照合する。受信確認中。
- Piano2 B2 は57音、冒頭に3和音。ミュート状態を確認する。テトBは受信一覧に未表示。
- 前回はユーザー指示で送信前に中止。再依頼を受け、現在の原本と受信先を再確認して同位置にコピー・照合する。
- 再取得でPiano2 B2は40音。テトB選択中、受信一覧はテトAのみ。パネルを確認する。
- 完了：テトBの受信IDとトラック名、空きを確認し、204拍から40音を転送。コピー側のみ重複5音の末尾を短縮。verified=40、synthv_get_notesで全音の音程・開始・調整後の長さ一致。仮歌詞la、未保存。
## B2 テトA → テトB 歌詞
- 目的・完了条件：204〜224拍の歌詞のみを転送し、歌詞一致と音程・位置・長さの保持を確認する。
- 全40音の開始位置一致、テトBは全件la。プレビューで変更40・結合0。
- 完了：歌詞40件を転送。verified=true、別途読み戻しでテトAの歌詞と全件一致、テトBの音程・開始・長さに変更なし。未保存。
## B2 Piano3 → テトC
- 目的・完了条件：52〜56小節を同位置へ転送し全音照合する。原本と受信先を確認中。
- Piano3 B2 は57音で冒頭が3和音。テトCは受信一覧に未表示。声部の指定または原本の修正が必要。
- 前回は送信前に中止。再依頼を受け、現在のPiano3を再確認し同位置へ転送・照合する。
- Piano3 B2は現在40音、4音の末尾に重なり。テトCのホスト画面取得でタイムアウト。接続を再確認。
- インスペクターからテトCを開きConnected確認。トラック名指定で一意に解決できず、画面のIDで確認する。
- 完了：テトCの空き区間に204拍から40音転送。コピー側だけ4音の末尾を短縮。verified=40、独立した読み戻しで音程・開始・調整後の長さ一致。仮歌詞la、未保存。
## B2 テトA → テトC 歌詞
- 目的・完了条件：204〜224拍の歌詞のみをコピーし、全音の歌詞一致とテトCの音程・開始・長さの保持を確認する。
- 各40音。10音目のみ約0.001041拍の開始差があり、音順で対応付ける。テトCは全てla。
- 完了：40件変更、verified=true。独立した読み戻しで全歌詞がテトAと一致。テトCの音程・開始・長さに変更なし。未保存。
## Synthesizer V の個別リテイク可否
- 目的・完了条件：現行MCPの対応範囲と公式APIの可否を照合する。
- 完了：登録5ツールとJava・Lua、公式NoteとRetakeListを照合。現行MCPは未対応、拡張可能。実機生成なし。
## Synthesizer V ノート別リテイク実装
- 目的：MCPとLuaで特定ノートのリテイクを実装し、安全な対象指定とテストを確認する。
- 実装・配置済み。Java122件、Python16件、Luaモックと配置済みJava/Lua間の模擬通信で単音・区間のallを確認。稼働中は旧版。次はBitwig再起動後にsynthv_retakeを確認。

## B2 テトB・テトC リテイク
- 目的：両トラック204〜224拍の全項目をリテイクし、生成数とノート保持を確認する。
- 実行中は旧版5ツール。テトB登録済み、テトCは前回画面で確認した同一セッション。
- 再起動後の新版MCPを確認。両トラックともグループUUIDと全40音の情報が再起動前と一致、checkretake成功。
- 完了：テトBとテトCで各40音、既定allを実機生成。各ID1の選択呼び出し成功、再取得で歌詞・位置・音高・長さ一致。未保存。
## Synthesizer V ノート別リテイク実装
- 目的：ノート指定・プレビュー・生成と選択、検証、ビルドと導入。
- 追加依頼：範囲一括も実装。公式 RetakeList に現在のアクティブIDの取得なし。生成数とノート保持を照合する。
- SynthVTool.java に single/range とプレビュー照合を追加。次はLuaと試験。
- Luaの生成と選択、重複参照拒否を実装。既存Python16件成功。追加指示でmode省略時はallに変更する。
- mode既定allを実装。Luaモックで区間境界、単音、全モード、共有・変更拒否、途中失敗の撤去に成功。
- Gradle test bwextension 122件成功。両README更新。バックアップ後にv5を配置する。
- 既存3ファイルのバックアップ ~/.bitwig-mcp/before-retake-b0njxizw。新版3件の配置と照合成功。稼働中は旧5ツール、再起動待ち。
- 配置済みのJavaとLuaを一時メールボックスで接続し、模擬SV2でrange 2音、single 1音、境界外保持、両方mode省略allを確認。
- 完了：再起動後のtools/list、実機でのrange既定all生成・選択呼び出し・ノート保持を2トラック各40音で確認。単音指定は模擬試験。
## プラグインのクラッシュ調査
- 目的：障害ログとリテイク実行時刻を照合し、原因と未確定事項を区別する。読み取りのみ。
- 5件ともMelodyneCoreF +0x13c1810、0x90のアクセス違反。最初の4件はリテイク前。エンジンログの直前処理を照合する。
- 完了：00:17:45〜00:18:24の5件すべてMelodyne 5.4.2.006の同一箇所。リテイク結果00:18:14〜15より前に4件。ARA未参照データの警告あり。根本原因の切り分けはコピーでARAと通常VST3を別々に確認。実曲変更なし。
## Melodyne 使用箇所の特定
- 目的：B2のリードボーカル、全トラックと保存データのMelodyne参照を読み取り、現存クリップと残存情報を区別する。
- 全18行のdevice_chain_listにMelodyneなし。現在のB2はbounce-19、保存ARA内の素材はbounce-14。旧版とログを比較中。
- 完了：全18アレンジャートラックのデバイス、音声一覧、LeadのLauncher 8枠、旧バックアップ、前回と今回のログを照合。旧bounce-14のARA編集は参照なしで破棄、現行B2はbounce-19。クラッシュとの因果は未確定。曲は変更なし。
## Melodyne クラッシュの解決手順記録
- 目的：ユーザー確認済みの復旧手順と未確認の点を区別して記録する。
- 完了：ユーザーが実施したトラック作り直しの手順と解消結果をAGENTS.mdに記録し確認。曲への追加操作なし。
## Melodyne クラッシュの公開報告調査
- 目的：削除後のクラッシュとトラック作り直しの事例を公開情報と照合する。
- 完了：Reddit、KVR、メーカー関連情報を日英検索。Beta 2・3の関連修正を確認したが、同一条件と回避策の報告は確認できず。

## README の整理

- 完了。ルート README.md に目的別リンク・初回準備・試聴例、bitwig-mcp/README.md に目的別目次を追加し、導入・API・用途別手順を再配置。相対リンク79件のファイルと見出し、従来の MCP 本文とコード例の保持、./audition --help、git diff --check を確認。

## SV2 の上書き保存の調査

- 完了。MCP 公開6操作、受信 Lua、公式 SV／Project と通常プラグインの仕様を照合。外部 .svp の即時保存なし。実ファイルの保存操作なし。

## SV2 の WAV 自動書き出し調査

- 完了。公開 MCP、BitwigAudioExport、BitwigTranscription、受信 Lua、公式のレンダーと SV／Project 仕様を照合。Bitwig 経由のステム出力を案内。実機出力は行わず。

## SV2 レンダリングパネル

- 完了。現行 MCP と受信 Lua に SV2 パネルの直接出力なし。可否確認のみとの明示で GUI 操作を停止。出力先選択画面まで開いた。WAV 出力なし。空の作業フォルダは削除済み。

## SV2 の CLI 書き出し調査

- 完了。導入版 2.3.1 の Info.plist、実行ファイル一覧、strings、公式マニュアルを確認。公開 CLI は見つからず。アプリ起動・出力なし。

## SV2 の歌い方の調整候補

- 完了。歌詞・受信 Lua・MCP と公式 Note／SV／Automation を照合。発音・表情・強弱の編集を候補に選定、実編集なし。

## DAW の MCP 比較

- 完了。公開実装の README と bitwig-mcp/README.md を grep で照合し、6製品を制作工程の操作範囲で分類。実機比較は対象外。変更は進捗記録のみ。git diff --check PROGRESS.md 成功。残作業・障害なし。

## SV2 調声 MCP の実装・導入

- 完了。synthv_tuning get/backup/edit/restore、Receiver v6、テストと README、手動試験手順を更新。Java 124（スキップ0）、Python 16、Lua の tuning／retake、実際のメールボックス経由での模擬 SV2 編集と復元・失敗時の巻き戻しに成功。JDK 21 でビルドした拡張と手動／自動受信スクリプトを配置し一致確認。旧版は ~/.bitwig-mcp/before-tuning-20261229-080438 に退避。実機試験は PROGRESS.md に残す。

## Bitwig MCP 活用事例の調査（完了）

- 目的は制作実績と公開例の区別。bitwig-mcp/README.md と本履歴のギター間奏・MIDI 連動検索・Spire の記録を grep / sed で照合。GitHub の March7-code、maxdahl、BANANASJIM と Reddit の作者報告を確認。回答用の調査のみで実機操作なし。PROGRESS.md から本履歴へ移動。git diff --check で確認。残作業・障害なし。再確認は各 README と投稿を参照。

## Bitwig MCP の制約調査（完了）

- Sliced の音高と公開 API の制約を確認。grep / sed で README・過去の実機記録・BitwigSamplerSlices.java を照合し、Python zipfile で extension-api-26.jar の controller/api 229クラスの関連名を検索。公式 Sampler と 6.1 Testing Notes も参照。全体平均は Single のみ実機確認記録あり。PROGRESS.md から本履歴へ移動、git diff --check で確認。調査のみ、障害・残作業なし。再確認時は同版の API と実装を参照。

## X-TOUCH MINI のモード制御可否（完了）

- rg / sed でスクリプト・Companion・Bitwig MCP の接続経路を照合。通常／評価の MCP 指定は未実装。本体仕様は X-TOUCH MINI RX MIDI DATA を参照。実機変更なし。PROGRESS.md から本履歴に移動。git diff --check で確認。残作業・障害なし。

## Bitwig MCP 原稿の事実確認（完了）

- rg / sed で Bitwig MCP、MIDI コピーの README、既存調査を確認。Bitwig 6.2 公式資料と SV スクリプト資料を照合。内蔵分離と外部処理、生ピッチベンドとノート移調、実装範囲を区別して回答。PROGRESS.md から本履歴へ移動。git diff --check で確認。実機変更・残作業・障害なし。再確認は対象版の README を参照。

## C2 Piano1 MIDI1 → テトA
- 完了。sv2.py send で224拍から71音を追加。synthv_get_notes で音高・開始・長さ全件一致、65小節頭のA3半拍と直前の既存音保持を確認。歌詞la、未保存。

## テトA C2 歌詞割り
- 完了。指定8行を割り当て、C1の発音位置に合わせ「つ」を227.375／243.3125拍から各0.125拍に独立化。C2全73音、124〜260拍の263音を照合し期待差分以外0件。最後の「か」は256拍。一時スクリプト撤去・再スキャン後も一致。未保存。

### MIDI クリップ比較の仕様案（完了）

- X-TOUCH MINI Companion/MIDI_COMPARE.md に比較表示、SHIFT＋上段8 の割当案、選択取得の検証条件を記載。routeReview、既存ガイド、ArrangementReader と照合し、Python で相対リンクと行末空白を確認。git diff --check 成功。仕様作成の残作業・障害なし。実装時は複数選択の列挙可否を実機確認してから着手する。現行のコピー操作は未変更。

### MIDI 比較の実装・導入（完了）

- 目的・完了条件：複数選択の正確な取得を先に検証し、可能なら Companion、MCP、SHIFT＋上段8 を実装・検証する。次は実行環境と選択経路の確認。
- 付属 JVM と bitwig.jar の ClipReadCheck（/private/tmp）で Kg1.gDu() の合成選択 2/1/0 件と hwt → ApiInstrumentNoteClipEvent.getTarget の同一性を確認。実画面からの伝播は未確認。次は選択限定 MCP とパネル実装。
- Reader / ArrangementController / ArrangementTool / McpServerManager を変更。通常の Gradle は Nyx エラー、--offline --settings-file local.settings.gradle.kts test bwextension 成功。拡張と XToutchMini.control.js をバックアップして導入。個人版のノート編集を保持し、Tests/controller.cjs を標準／導入用で通過。再起動後に CLI で確認する。次は Companion。
- 実機再起動後、CLI arrangement_selected_note_clips で1件39音から、同時刻の別トラック2件39音＋60音に変化。未照合0、切り捨てなし。
- ClipComparison.swift / CompareModel.swift に選択デコード、境界・反復、差分、再取得と曲切替監視を追加。次は描画・接続とテスト。
- ComparePanel.swift / App.swift / Bridge.swift に表示と @4 比較セッションを接続。ClipComparisonTests.swift と SelectionTest.java を追加。Swift の描画関数の隔離エラーを解消し、制限環境での AppKit signal 6 後に通常環境 ./swift-local test 全39件成功。MCP テスト・ビルド再成功。次はアプリと接続の実確認。
- ./build.sh 署名成功。起動後 @4 とノブ・ボタンの模擬送信、実画面で同名2件、上下・重ね、A/B交換、差分のみ、2倍、1→2/17箇所を確認。最終見直しで一覧高さを行数に合わせ、描画の境界を保護。次は再検証と文書更新。
- 最終結果：一覧サイズ、描画境界、終了時の表示リセットを見直し、各 README と MIDI_COMPARE.md を更新。MCP 125件・Swift 39件成功、node --check と標準・個人版の controller.cjs、./build.sh、codesign --verify --deep --strict、Tests/loopback.py と @4 接続、導入ファイル cmp、文書リンク、git diff --check 成功。更新版を起動中。曲の編集・保存なし。実ボタンなど未確認の範囲は PROGRESS.md 参照。

### MIDI 比較の再生・編集同期とホイール（完了）

- 目的・完了条件：再生ヘッド、発音位置の強調、ズーム追従、A/B差分への明示的な移動を実装し、通信と描画を検証する。次は既存の transport API と割当確認。
- XToutchMini.control.js、App.swift、Bridge.swift に比較専用 @5 再生状態・位置通知を追加。Tests/controller.cjs を標準・個人版で実行。上段4で追従、6/7でA/Bへ。ジャンプは既存 MCP の transport_control seek を利用する。
- 追加依頼のホイールズームを含めて CompareTransport.swift と CompareModel.swift に同期、表示範囲、移動先検査を実装。単独表示は MCP から再生状態を取得。次は描画とホイール入力。
- RollWheel.swift・ComparePanel.swift にポインター基準のズームと緑の再生位置、ノート強調を追加。./swift-local build 成功。追加要望の編集同期は対象を固定、約350msごとに選択を読み、選択外は元の位置・content_ref を照合して補う。現行 MCP で選択解除後の個別読み直しを確認。次は自動テストと実画面確認。
- ./swift-local build 成功。CompareTransportTests.swift に位置変換、ズーム、通信、曲違い拒否、編集・選択解除を追加。更新と停止中のジャンプ検証・位置復帰についてユーザー承認済み。次は全テストとリリースビルド。
- 通常環境 ./swift-local test 全44件成功。MIDI_COMPARE.md と x-touch-mini/README.md に同期、ホイール、移動と更新の制約を反映。次は更新版へ切り替えて実機検証。
- 更新アプリと個人版スクリプトをバックアップ・導入。実機停止中に上段6相当の通信で270.7430566891562→268拍→元位置完全一致。模擬再生データで緑線、発音強調を確認。実画面のホイール1ページで4096倍まで動いたため、最終見直しで連続入力を90msごとに1段階に制限、テスト追加。個別取得時の合計上限判定も共通化。次は再ビルドとホイールの再検証。
- 最終確認：./swift-local test 45件成功、./build.sh と codesign --verify --deep --strict 成功、標準・個人版 node Tests/controller.cjs と node --check、git diff --check 成功。署名済み最終版へ切替後に実画面で停止位置とホイール×1→×2→×1を確認。模擬接続を解放。楽曲ノート編集・保存なし。物理操作と実再生・編集同時確認は PROGRESS.md に記載。

### 比較パネルのスケール背景（完了）

- 目的・完了条件：Bitwig のグローバルスケール内の音高行を #404040 で表示し、スケール変更への追従も検証する。次は既存スケール定義の照合。
- project_snapshot の global_scale は A Minor。付属 JVM で Bitwig 6.2 Beta 3 の標準23スケールの音程を照合。次は既存 snapshot の監視と描画に追加する。
- CompareScale.swift と CompareModel.swift、ComparePanel.swift、MIDI_COMPARE.md、CompareScaleTests.swift を変更。既存 project_snapshot の取得処理を共有し、コントローラー接続時も750ms間隔で確認。次は全テストとビルド。
- 付属 JVM で23スケール全音程を照合。SwiftUI 色の sRGB 変換は [64, 64, 64]。./swift-local test 46件、別パス ./build.sh、codesign --verify --deep --strict、git diff --check 成功。更新版へ切替、61178 の待受確認。選択が1件のため詳細図の実画面確認は未実施。曲・設定は変更なし。

### スケール背景の減光（完了）

- ComparePanel.swift と MIDI_COMPARE.md を #202020 に更新。SwiftUI の実指定を sRGB に変換し [32,32,32] を確認。./build.sh、codesign --verify --deep --strict、git diff --check 成功。旧版を保存し更新版の61178待受確認。残作業なし。

### MIDI 単体表示と選択トラック比較（完了）

- 目的・完了条件：1クリップの詳細表示、選択トラック1件の全MIDI表示、複数トラック比較を切替可能にし、取得と描画を検証する。次はトラックの選択集合の調査。
- 追加希望で ComparePanel.swift と MIDI_COMPARE.md の色を #303030 に変更。Bitwig の AbstractTrackProxy が使うエディター選択から yQw → hzB → gDu を確認。BitwigArrangementReader / ArrangementController / ArrangementTool / SelectionTest に selected_tracks を追加。次はテストと拡張導入。
- ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功。旧版をバックアップし導入、cmp 一致。実行中の旧版で selected_tracks が未定義のため手動再起動依頼。次は Companion のモード切替。
- 再起動後の実MCPで選択1トラックの15クリップ949音を照合、未一致0件。ClipComparison.swift / CompareModel.swift / ComparePanel.swift にトラック集約、ノブ4・画面切替、単体時の実音表示と横移動を追加。次はテストと実画面。
- MCP実機でトラック2件（15＋4クリップ、1133音）、クリップ単体39音を同時に区別。./swift-local build 成功。CompareModeTests.swift と Tests/controller.cjs を追加・更新しノブ4を標準版／導入版で確認。次はテストと署名付きビルド。
- Gradle 126件、Swift 49件成功、sRGB [48,48,48] 確認。MIDI_COMPARE.md と Companion・コントローラー・MCP の README を更新。次は導入して実画面で選択を照合。
- 最終見直しで単体の表示範囲・選択変更時のインデックス・単体時の比較操作無効化を確認。./build.sh、codesign --verify --deep --strict、cmp、git diff --check 成功。更新版で単体39音と2トラック（949音＋184音、差分672箇所）の往復、スケール行を実画面確認。1トラックは実MCP読取と合成データによる集約を確認。テスト接続終了、楽曲変更なし。

### MIDI 比較のコード判定（完了）

- 目的・完了条件：クリップ／トラックの単体および全選択のノートから、コード名を時間軸に表示して再生と編集に追従させる。次は既存の判定処理の照合。
- CompareChords.swift に全選択の音高集合・最低音からの判定、同時音／1拍モードを追加。CompareModel.swift / ComparePanel.swift で全行を集約し、コード欄、再生位置・ホバー、ノブ5押下のモード切替を実装。次はビルドと合成データ試験。
- ./swift-local build 成功。CompareChordTests.swift に判定・重複・休符・拍境界・全選択・編集再計算・整列方式の試験、Tests/controller.cjs にノブ5を追加。標準版と実機導入版の node Tests/controller.cjs 成功。次は全テストと署名付きビルド。
- 実機環境 ./swift-local test 53件成功。MIDI_COMPARE.md、Companion とコントローラーの README に操作、判定と限界を記載。次は実画面と署名検証。
- ./build.sh で更新版を導入、codesign --verify --deep --strict と git diff --check 成功。模擬信号で実際の選択2トラックの合算と1拍モードの表示を確認。検証終了後 Companion を再起動し待受確認。物理ノブは未操作。残作業・障害なし。

### MIDI 比較の選択追従と単体色（完了）

- 目的・完了条件：選択変更の自動取得可否を確認し、可能な範囲で実装とテストを行う。
- 現モード内で追従。クリップ固定は任意にする。単体のノート色を Bitwig と一致させるため、ArrangementSnapshot と BitwigArrangementReader に RGB を追加し拡張をビルドする。
- ./gradlew --settings-file local.settings.gradle.kts test bwextension 成功、既存拡張を退避して導入、cmp 一致。Bitwig 再起動後に color_rgb を確認。Companion の ClipComparison、CompareModel、ComparePanel に選択追従、任意固定、単体色を実装。次はテスト。
- 55テストとリリースビルド成功。実機応答はクリップ1件とトラック2件。クリップRGBが0のため透明色の判別を追加し、再検証する。
- 透明ならトラック色を使うよう修正。CompareTransportTests に選択追加・解除・再選択・固定競合・色変更・透明・黒を追加。MIDI_COMPARE.md と各 README 更新。Gradle test bwextension、./swift-local test 全55件、./build.sh、codesign --verify --deep --strict、git diff --check 成功。更新版起動、61178 待受確認。
- Bitwig 再起動なしで CLI arrangement_selected_note_clips の実機応答から選択クリップ1件（透明）と選択トラック2件の色を確認。実画面での選択変更は既存の手動確認項目を参照。

### MIDI 比較の固定操作（完了）

- 目的・完了条件：通常時の再取得を取り除き、上段1でクリップ固定を切替。取得失敗時だけ手動再試行でき、自動復旧も検証する。
- CompareModel と ComparePanel で固定操作と取得処理を共通化。ClipComparison、CompareTransport の案内と MIDI_COMPARE.md、各 README を更新。Tests/controller.cjs は標準・導入版とも成功。次は最終整理と再テスト。
- 最終整理：監視処理の名前と固定判定を整理し、更新後の行数で次の待機間隔を決定。CompareTransportTests にトラックモードで固定しない試験を追加。初回56件成功、再検証・署名ビルドへ。
- 最終確認は ./swift-local test 57件成功、node Tests/controller.cjs 標準・導入版成功、./build.sh と codesign --verify --deep --strict、git diff --check 成功。旧版退避後に更新版起動、61178待受確認。物理操作は既存の確認項目に残す。

### 選択固定の点灯色（完了）

- 目的・完了条件：ComparePanel.swift で固定中だけ明るい緑背景と黒文字を表示し、解除時の外観、操作は維持。テストと署名ビルド後に反映。
- 緑背景と黒文字の変更で57件、署名ビルド成功。追加要件は上段1 LEDの点灯・消灯。Bridge の既存9番目の値を固定フラグに使う。
- 最終整理で App.swift と Bridge.swift の状態参照を既存のコールバック方式に統一。返信を共通化し、Tests/controller.cjs に点灯と消灯の試験を追加。操作ガイドも更新。
- 最終確認は ./swift-local test 57件、標準と導入版の node Tests/controller.cjs、./build.sh、署名、git diff --check 成功。旧版退避・更新版起動後、選択1件で模擬 @4、@3,89、@4、@3,89 の返信9番目は0→1→1→0。物理LED目視は既存の確認項目に残す。

### ルート音の背景（完了）

- 目的・完了条件：グローバルスケールのルートだけ各オクターブで淡い黄系に変更。その他の色を維持し、同じ構成音でルートだけ変わる場合も検証する。
- CompareScale.swift でルートを保持。ComparePanel.swift と MIDI_COMPARE.md のルート背景を #403E2C に設定。CompareScaleTests.swift に平行調と複数オクターブの確認を追加。テストとビルドへ。
- ./swift-local test 全57件、./build.sh、codesign --verify --deep --strict、git diff --check 成功。旧版を退避し更新版起動、61178待受確認。実画面の色味は未確認。

## Companion ナビゲーション（2026-12-29 22:45 JST・実装導入済み）

- 着手。ALT＋上段8で一覧、ノブ1・クリックでキュー移動とビュー追従。既存差分を保持し、API確認後に実装・テスト・ビルド。
- コントローラーとApp・Bridge・Navigation、試験を実装。標準・個人版の一時コピーでnode試験成功。./swift-local test を /private/tmp/xtnav.zD3k/test.log で確認中。
- Swift 59件成功。共通パネル設定を整理、一覧変更時と選択変更時だけ詳細送信。空一覧・古いクリックの回帰試験追加。最終 test と build.sh は /private/tmp/xtnav.zD3k/{final,build}.log を確認。
- App・Bridge・Navigation、NavigationTests、controller.cjs、標準と個人版スクリプト、両README、.agents/x-touch-mini.mdを更新。./swift-local test 59件、標準・導入版 node Tests/controller.cjs、./build.sh、署名、git diff --check 成功。61179 は Bitwig が使用中。59327 で隔離した Bridge の64件分割受信・古い要求除外・クリック返信・生存通知・切断を確認。
- ユーザー指定で個人版を Controller Backups/X-TOUCH MINI/20261229-224421 に退避し更新。Companion を再起動し 61178 待受確認。Bitwig は終了していない。実機確認は PROGRESS.md 参照。

## ナビゲーションのBPM入れ替え（2026-12-29 22:56 JST・導入済み）

- 着手。上部に現在BPM・入力・入れ替えを設置し、143→80→143と外部更新を検証して個人版へ反映する。
- App・Bridge・Navigation・標準/個人版スクリプト・NavigationTests・controller.cjs を実装。両版node試験で143→80→143、失敗・外部変更を確認。./swift-local test は /private/tmp/xtbpm.iWfM/test.log。
- Swift 61件成功。BPM欄をtempoBarに分離し、値の購読をBitwig MCPと整合。再試験とビルド中（/private/tmp/xtbpm.iWfM/final.log、build.log）。
- 両README、.agents/x-touch-mini.md更新。整理後Swift 61件・標準と導入版のnode・build.sh・署名検証・git diff --check成功。Controller Backups/X-TOUCH MINI/20261229-225540 退避後に更新。Companion再起動後、模擬接続で実画面に80を入力しボタン2回で現在143→80→143、欄80→143→80を確認。実曲は未変更。

## D1 Piano1 → テトA
- 完了。67〜74小節、264拍から39音を転送。テトAの258〜300拍は事前に空。verified=39、独立読み戻しで39音。コピー側の16、18、20音目のみ末尾の重複を解消（最大約5.7ms）。歌詞la、未保存。

## Companion 横長タイムライン
- 進行中。表示切替と1拍移動を実装し、テスト・導入を確認。
- App・Bridge・Navigation・BeatTimeline・標準JSを変更。@5の位置通知を共用。Swift試験開始。
- 標準JS試験成功。Swift全体はCompareModeTests付近でsignal 6。追加試験込みで再実行。
- JSの移動と位置送信を共通化、一覧の元フレーム復帰、README更新。Swift再試験でナビ6件通過後PanelTests付近でsignal 6。整理後に再検証とビルド。
- XCTest非同期処理の終了時にsignal 6、dSYM生成が制限されたため通常環境で再試験とビルド。旧版をtimeline.DYJTMlへ退避。
- 完了。共通化後、通常環境でSwift 63件、標準・個人版node Tests/controller.cjs、build.sh、署名、git diff --check成功。個人版に差分導入・Companion再起動。模擬接続の実画面で67.1→67.2→73.1、T/P,265/P,288/Tを確認し終了。BPM入力80を復帰。

## Companion ホイール操作
- 進行中。通常ズーム、SHIFT表示だけ移動、ALT再生位置と追従移動。実装・試験・導入を確認する。
- BeatTimeline、Navigation、NavigationTestsに操作と追従状態を追加。Swift試験開始。
- Swift 65件成功。追従をページ・固定・位置追従に整理、ラベル間隔と表示終端を共通化。README更新。再試験・ビルド。
- 再検証65件、node、署名検証、git diff --check成功。wheel.VFXOx6退避済み。更新版を模擬接続で確認する。
- 完了。更新版を再起動。実画面の模擬接続でホイール32→16→32拍と拡大後の67.1→67.2クリックを確認。修飾キーは単体試験で検証。模擬接続は終了済み。

## D1 Piano2 → テトB
- 完了。264〜296拍。verified=39、テトBの独立読み戻しで全音の音高と開始一致。16・18・20音目の末尾をコピー側で丸め補正。最大差0.000000386拍。仮歌詞la。未保存。

## D1 テトA→B 歌詞と譜割り
- 完了。D1のテトBを39→42音に分割、歌詞・開始・長さはテトAと全件一致しBの音高を維持。一時スクリプト撤去・再スキャン後、テトA全487音とBの対象外368音の不変を確認。未保存。

## MCPでの譜割り同期の可否
- 調査完了。公開7ツール・SynthVTool.java・BitwigReceiver.lua・D1の実行済みLuaを照合。既存歌詞転送は分割非対応。受信側にsetTimeRangeとaddNoteを組み込む案。実装・曲変更なし。

## sync_rhythm 実装
- 進行中。Java・Lua・試験・文書を更新し、既定維持と同期の検証・導入を行う。
- 追加依頼。ナビをタイムライン初期表示にして切替と起動状態を検証。
- ナビ初期値・テスト・両README更新。標準と導入版node成功。default.RbCdrsに退避。同期は重なりから単音対応を判定、プレビューで対象を固定。
- SynthVToolとSynthVRhythmに同期計画、preview_token、読み戻しを実装。Javaビルド確認を開始。
- Java compileJava成功、Receiver v7にcheckrhythm/rhythmの検査・Undo・巻き戻しを実装。模擬検証開始。
- D1データで複数経路を検出。同一グループ同音高に限定して許容し、異音高の曖昧な対応は拒否。Java模擬試験追加。
- D1の控えでJava計画とLua模擬受信を連結し、実編集後の42行と完全一致。トークン検証共通化・復元検査・再適用試験と文書を整備。全試験・ビルド開始。
- 全試験Java128、Python16、Lua3、標準・個人版node、D1保存データ再照合とビルド成功。導入確認へ。
- 完了。導入前の差分はSynthV関連3クラスのみ。~/.bitwig-mcp/before-rhythm.HT7D0Q に旧版を退避。拡張・Receiver v7両版のファイル一致確認。タイムライン初期表示はコントローラーの初期値のみ変更し、整理後の標準・個人版でnode再試験成功。実曲は未変更。

## 2026-12-31 OB-Xf 拡張設計（完了）
- vst/docs/obxf-plan.md に共通化範囲、実装順と合格条件を記載。git diff --stat と rg で PHAZ6 と上流 598d372 を照合。Python で ParameterList.h の初期12 ID が各1件と確認。設計の残件・障害なし。実装・ビルドは未実施。着手時は段階0の製品分離から。

## 2026-12-31 DENS8 初回ビルド（完了）
- vst/dens8 に OB-Xf 598d372 を展開。build.sh、.gitignore、UPSTREAM.md を整備。./build.sh で Release arm64 OB-Xf.vst3 を生成、obxf-tests 144件成功。codesign --verify --strict 成功、Pedalboard で106パラメーター、44.1/48 kHz のステレオ発音を確認。残件・障害なし。未導入。独自製品化時は識別子・保存先の分離から。

## DENS8 製品分離（2026-12-31 完了）
- vst/dens8 の CMake、build.sh、Utils、製品表示・ロゴ、CLAP情報、state.cpp、scripts/check_dens8.py、README・UPSTREAM を更新。PhAz/Dns8、audio.phaz6.dens8。macOS は通常 ~/Music/PHAZ6 Audio/DENS8 を使用。FXPと状態XMLの互換性を維持。
- ./build.sh 145件、codesign --verify --strict、VST3ファクトリーの両CID比較、scripts/check_dens8.py で原版との同時ロード、106項目、621音色のファイル一致、設定分離、復元・44.1/48 kHz発音確認。依頼範囲の残件・障害なし。Bitwigへの導入・実画面確認は未実施。

## DENS8 Bitwig導入（2026-12-31 完了）
- ユーザー用VST3へditto、diff -qr・codesign --verify --strict成功。New 2にdevice_insert、Bitwig Plug-in Host ARM64でロゴ、Next/Prev、Cutoff変化・164.8 Hz復元を確認。track_send_midi 60/62でトラック・Masterの左右メーター発音と消音確認。New 2未保存でGUIを維持。残件・障害なし。

## DENS8 v0.2 MCP 読み取り実装・配置（2026-12-31 完了）
- SynthParameters と SynthTool に PHAZ6 と DENS8 の走査・ID照合・引数検査を集約。BitwigDens8、McpServerManager、Phaz6系、両テスト、両README、vst/dens8/docs/bitwig-mcp.md、scripts/check_bitwig_inspect.py を変更。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全152件成功。旧版は ~/.bitwig-mcp/before-dens8-02.Xv58Re に退避、新版配置とcmp成功。plugin_parameters の実機データをビルドしたJavaに渡し現在値・最小・中央・最大48点の表示一致と全104値不変を確認。実機の新ツール呼び出しだけPROGRESS.mdに継続。

## DENS8 v0.2 実機の最終確認（完了）
- Bitwig再起動後にCLI listでdens8_inspect登録を確認。New 1の空のInst 1で未挿入時の拒否を確認し、DENS8をCID指定で挿入。python3 vst/dens8/scripts/check_bitwig_inspect.py 'New 1' 0 --device 0 成功。12項目の名前・パス・正規化値・表示値が一致し全104公開値不変。phaz6_inspectはDENS8をクラスID不一致で拒否。未保存のまま配置を維持。残件・障害なし。

## DENS8 v0.3 編集・試聴・復元の実装（2026-12-31）
- BitwigDens8、SynthTool、McpServerManager に12項目の plan/apply/audition/revert を追加。PHAZ6 のセッションから SynthEdits に計画、再送、競合検出、逆順復元を抽出。SynthParameters と BitwigApiFacade で安全確認と試聴処理を共有。両製品のアダプターとテスト、README、DENS8 の docs/bitwig-mcp.md、scripts/check_bitwig_{inspect,edits}.py を更新。
- bitwig-mcp で JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 成功、160件合格。Pedalboard で導入済みVST3の12項目を変更し全106項目が復元一致。48kHz MIDI60 の発音で AmpEnvRelease 0.55→0.05→0.55 の残響区間RMSは約0.036→0→0.040。
- 旧拡張を ~/.bitwig-mcp/before-dens8-03.rFzfSQ に退避し新版を配置、cmp一致。起動中は旧版。再起動後の実機試験は PROGRESS.md へ。

## DENS8 v0.3 実機確認完了（2026-12-31）
- 再起動後 list で5ツール確認。New 1 の空の先頭トラックにDENS8を挿入。python3 vst/dens8/scripts/check_bitwig_inspect.py 'New 1' 0 は挿入直後にパス不足、読み込み後と復元後に12項目照合・104値不変で成功。
- python3 vst/dens8/scripts/check_bitwig_edits.py 'New 1' 0 --play-and-revert 成功。計画時不変、AmpEnvRelease 約1000→344 ms、再送結果一致、MIDI60/80/600msのピーク69・68とNote Off送信、全104値復元誤差0。再生・録音停止、DENS8は残し保存なし。変更は進捗と .agents/bitwig-mcp.md の知見のみ。残作業なし。

## DENS8 v0.4 プリセットと ANALOG LAB 実装完了（2026-12-31）
- 計画3。vst/common の PresetLibrary.h と LabAnalysis.h を PHAZ6 の PresetBrowser.h、FmLab.h と DENS8 の AnalogLab.h で共有。検索、評価、32件の履歴、波形と FFT。旧星なし行は5。設定と音色 ID は製品ごとに分離。
- ObxfEditor、ObxfEditorMenus、ObxfProcessor、LabPreview、LabRender、tests/state.cpp、README と docs/analog-lab.md を更新。適用まで本体を変更せず、独立したエンジンで事前レンダー。試聴・取消前後のDAW状態、評価維持、明示適用と履歴、再生時抑止、processBlock出力、画面を検証。
- ./build.sh と cmake --build ignore/dens8 --parallel 5 --target obxf-tests OB-Xf_VST3、全148件成功。追加 [lab] 3件74アサーション、ignore/dens8/lab.png 目視確認。scripts/check_dens8.py で621音色、106項目、44.1/48 kHzの発音と状態復元成功。PHAZ6 ./test-browser.sh と PHAZ6_VST3 ビルド・署名確認成功、PHAZ6は未配置。
- 旧版は ~/.bitwig-mcp/before-dens8-04.XY9fnx に退避。DENS8 をユーザー VST3 に配置、diff -qr と codesign --verify --strict、導入先ペダルボード48 kHz発音成功。Bitwig上の再読込確認は PROGRESS.md。

## DENS8 v0.4 Bitwig実機確認完了（2026-12-31）
- New 1の空のInst 1に device_insert。EXPERT と ANALOG LAB v0.4 を往復。A/Bで波形・スペクトル変化、候補試聴でトラック・マスターメーター出力。Bouncing Phaser検索1件、星4を付け取消。Favorites 1件、履歴なし、plugin_parameters 104件全一致。
- Apply preset で52項目変更、Recent 1件。python3 vst/dens8/scripts/check_bitwig_inspect.py 'New 1' 0 成功。元の A Modern Day Warrior を再適用し104値の最大誤差0。新規の試験用評価と履歴だけを一時退避。LABを開きプロジェクト未保存。変更は進捗と知見のみ。残作業なし。

## DENS8 v0.5 マクロ実装・Bitwig実機確認完了（2027-01-01）
- 共通 MacroRoutes.h、MacroControls.h を PHAZ6 Macros.h、MacroPanel.h と DENS8 で使用。符号付き深さ、重複排除、合算、空き行検索、ノブ・深さ・変化幅を共通化。PHAZ6 既存値とIDは維持。
- Dens8Macros.h、Dens8MacroPanel.h、ParameterCoordinator、ObxfProcessor、Program、StateManager、Utils、configuration、LabRender、AnalogLab で4×8経路・12対象、20 ms補間、推奨経路、版付きXMLと旧版移行。tests/state.cpp、scripts/check_dens8.py、README、UPSTREAM、docs/macros.md 更新。
- cmake --build ignore/dens8 --parallel 6 --target obxf-tests OB-Xf_VST3、全152件合格。Cutoff単独7 assertions後に拡張。比較用にノイズ乱数をテスト内で固定。変更前保存の [engine-golden] 111ケース一致。check_dens8.py と原版の同時ロード、621音色・44.1/48kHz・VST3状態往復成功。PHAZ6 ./test-browser.sh、PHAZ6_VST3、tests/check_macros.py 成功。PHAZ6は配置せず。
- v0.4を ~/.bitwig-mcp/before-dens8-05.KT6ag0 に退避、ユーザーVST3に配置しcodesignとdiff一致。Bitwigの検証用New 2でGUIの推奨割り当て、4レーン0〜2拍の直線補間を実際に再生しM1〜4が20/40/60/80%へ追従、既存104値不変、先頭復帰後108値一致。New 2の保存確認後New 1のエンジン稼働を確認。選択がInst 1に変わったため以降操作せず。残作業なし。

## 2027-01-01 DENS8 v0.6以降の計画策定（完了）

- DENS8 v0.5 と PHAZ6 0.9.13 の作業ツリーを照合。vst/docs/dens8-plan.md に LAB 編集、MCP、EDGE、VOICE PRINT、ステレオ FX、v1.0 の合格条件と共有範囲を記載し、vst/docs/obxf-plan.md からリンク。
- Python pathlib で両文書の相対リンク19件と末尾空白を検査し問題なし。git diff --check -- PROGRESS.md vst/docs も成功。計画のみのためビルド・実機変更なし。残作業・障害なし。実装依頼時は CURRENT の Cutoff 連携から開始する案。

## DENS8 v0.6 LAB 実装・導入完了（2027-01-01）

- vst/common/MacroHandle.h に PHAZ6 source/ui/MacroPanel.h のドラッグ、取消、座標判定を抽出。DENS8 src/AnalogLab.h、Dens8MacroPanel.h に12項目の直接編集、BASE/NOW、M1〜4割り当て・更新・取消、PREVIEW保護、試聴破棄を実装。DSP、ホストIDと状態形式は維持。src/tests/state.cpp、README、UPSTREAM、docs/analog-lab.md、docs/macros.md 更新。
- テストで試聴レート初期化を追加。試聴停止とジェスチャー終了を分離し連続ドラッグを確認。cmake --build ignore/dens8 --parallel 6 --target obxf-tests OB-Xf_VST3 相当、[lab] 4件165 assertions、全153件合格。ignore/dens8/edit06.png、drop06.png を目視。scripts/check_dens8.py と原版同時ロード、621音色、44.1/48kHz、状態復元成功。PHAZ6 ./test-browser.sh、PHAZ6_VST3、tests/check_macros.py 成功。PHAZ6は未配置。
- v0.5を ~/.bitwig-mcp/before-dens8-06.eGhGgz に退避しユーザーVST3を更新、codesign --verify --strict と diff -qr 成功。実装の残作業・障害なし。Bitwig内の操作は未検証。次の実機確認時は再起動後、検証用音色でCutoff、M1、PREVIEW取消とホスト追従を確認。MCP追加は別版0.6.1。

## DENS8 v0.6 Bitwig実機確認完了（2027-01-01）

- 検証用 New 2 の DENS8 で check_bitwig_inspect.py と check_bitwig_edits.py --play-and-revert 合格。Release 1000→344ms、ピーク64/64。4ノブを20/40/60/80%にして残る104値不変。
- GUIで12項目をドラッグし plugin_parameters、dens8_inspect で照合。Cutoff 164.8→258.5Hz、M1深さ+40%・ノブ50%でNOW 1.0kHz、再ドロップの−45%を取消。PREVIEWで編集無効、Cancel後に1行だけ+40%保持。Clear後全108値を復元し誤差0。画像は vst/dens8/ignore/dens8/bitwig06-{lab,m1}.png。コード変更なし。
- 検証タブを閉じNew 1のPHAZ6表示を確認後、Bitwigプロセスが切り替わった。旧エンジンexit 0、再接続後はNew 1のInst 1が選択、エンジン有効。切替理由不明。既存曲の保存や追加変更なし。DENS8検証の残作業なし。

## DENS8 GUI操作とBitwig MCPの原因調査完了（2027-01-01）

- BitwigStudio-previous-run.log、ホストのsample、SynthTool、BitwigDens8、BitwigPluginParameters と前回の操作結果を照合。画面取得の -10005 は画面操作ツールの応答。ramona-server 切断はエンジン切替・終了時。GUI失敗時もMCPで108値を取得でき、エディター再表示でGUI復帰。初回のタイムアウトの直接原因は未確定。今回 project_snapshot 3回成功（0.097〜0.113秒）。
- Bitwig MCP 起因の証拠なし。製品コード、設定、プロジェクト変更なし。.agents/macos.md に再接続手順を記録。残作業なし。

## DENS8・PHAZ6 の MCP 改善案（2027-01-01 完了）

- v0.6実機記録と BitwigDens8、SynthParameters、ExternalDeviceTool、PHAZ6文書を照合。vst/docs/bitwig-mcp-improvements.md に4ノブ、共通検証、対象固定、画面診断と内部経路の段階案を記載。Pythonで相対リンク4件と末尾空白を検査し合格。提案のみで実装・実機変更なし。検討の残作業なし。

## MCP安全性改善・DENS8 v0.6.1 実装と配置（2027-01-01 完了）
- BitwigDens8、SynthEdits、SynthTool の include_macros で4ノブ＋基準値12個の一括操作。PluginGuard、SynthParameters、ExternalDeviceTool、McpServerManager で plugin_status と plugin_set_checked を追加。旧 API を維持。tools/check_synth.py と test_check_synth.py、BitwigDens8Test、Dens8EditsTest、PluginGuardTest、bitwig-mcp/README、vst/dens8/README と docs/bitwig-mcp.md を更新。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 165件、python3 -B tools/test_check_synth.py 5件合格。拡張ZIP全件CRC検査、旧版から削除エントリーなし。~/.bitwig-mcp/before-dens8-061.kM6iiQ に旧版を保存し、Extensionsに配置、cmp一致。実装と導入の残作業なし。再起動後の実機照合をPROGRESSに分離。

## DENS8 v0.6.1 MCP マクロ操作の計画照合・回帰試験（2027-01-01 完了）
- 既存のオプトイン4ノブと共通 SynthEdits・SynthParameters・SynthTool を確認。Dens8EditsTest はホストパスと編集キーを分け、実機で確認済みの4名称・パスと合成104項目で取得・計画・適用・再送・試聴・復元を検査。tools/test_check_synth.py で DENS8 / PHAZ6 の試聴失敗時の復元も検査。vst/dens8/docs/bitwig-mcp.md に実機確認手順を追加。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 166件、python3 -B tools/test_check_synth.py 6件合格。拡張は導入先とcmp一致、差し替え不要。起動中の list --schema は旧版。再起動後の確認だけ PROGRESS.md に継続。

## DENS8 コンパクトUI設計（2027-01-01 完了）
- 内蔵VectorThemeとZoom、LABの拡縮を照合。vst/docs/dens8-compact.md と dens8-compact.svg に75/85%時の配置案、既存設定の扱い、検証条件を記録。NSImageで864×432を描画し目視、PythonでXML、矩形境界、相対リンク検査合格。設計のみ。製品コード・ユーザー設定は未変更。残作業なし。

## Companion 選択クリップのピアノロール設計（2027-01-01）
- 設計完了。X-TOUCH MINI Companion/PIANO_ROLL.md に操作、試聴、選択と版の照合、一括編集、試作条件を記載。ComparePanel、ClipSelection、BitwigArrangementMidi を照合し、対象変更・応答断の扱いを見直した。
- Python で相対リンクと行末空白を検査、git diff --check 成功。設計のみ。実装時は空クリップ取得、試聴とUndoの実機確認から開始。

## Companion ピアノロール Phase 1 実装（2027-01-01）
- App・ComparePanel/Model・ClipComparison・RollEditor・PianoRoll・RollEditorTests と利用手順を更新。MCP の ArrangementReader、MidiEdit、ApiFacade、ツール登録・検証、SelectionTestを更新。単音編集、スナップ、選択と版照合、試聴停止を実装。最終整理で送信中の表示、旧版案内、スクロール、試聴セッションを見直した。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 172件成功。./swift-local build、./build.sh、codesign --verify --strict、単独Swift検証、模擬MCPとAppKitイベントによる追加・移動・伸縮・削除・取消・試聴送信、git diff --check 成功。./swift-local test はXCTestなしで未実行。旧拡張をbitwig-mcp/build/pre-piano-roll.UaYZigへ退避、配置後cmp一致。Companion新版起動、61178待受確認。Bitwig再起動後の実機確認はPROGRESS.mdに継続。

## Companion ピアノロール Phase 1 実機確認（2027-01-01）
- Bitwig完全終了後に新版3項目の登録を確認。New 1の空トラックに一時FM-4と合成1音を挿入。選択した非ループ4拍クリップを空にし、Companion実ソースのSwift検証で追加、移動、伸縮、削除、古い版と選択消失後の拒否、Undo/Redoを読み戻した。編集から確認まで73〜95ms。試聴応答38.3〜57.4msは通信往復で実発音遅延ではない。
- 常駐メニューの自動取得はタイムアウト。PianoWindowを同じソースから単独起動し、FM-4・Masterの試聴メーター反応と停止を確認。ドラッグ終端で試聴対象が変わったと出る競合を再現。RollEditor.swiftで最後の発音照合後に編集し、途中の古い試聴は省く。PianoRoll.swiftの描画を範囲内に制限。最終整理後に実機で左入力、16分スナップ、連続3回の音程移動・伸縮、右削除を再検証しエラーなし。
- ./swift-local build、./build.sh、codesign --verify --strict、単独Swift検証とAppKit合成操作、git diff --check 成功。テスト素材とFM-4を除去し0クリップ、Inst 1の空チェーンと停止を確認。保存なし。検証用プロセス終了、修正版Companionを起動し61178待受確認。実発音遅延とXCTest全体は未測定・未実行。

## Companion ピアノロール Phase 2（2027-01-01）
- 完了。PianoRoll.swift、RollChanges.swift、RollEditor.swift とテスト、README、PIANO_ROLL.mdを更新。ブラシ、軌跡消去、矩形選択、グループ移動・伸縮・複製、VEL、⌥ホイール、Bitwig全体のUndo／Redoを実装。
- Bitwig MCP の ArrangementMidiEdit、ArrangementMidiEditTool、BitwigArrangementMidi、BitwigArrangementReader とテスト、READMEを更新。版付きbatchとcopyを導入。JDK21 Gradle offline テスト174件成功。前版をbitwig-mcp/build/pre-piano-roll.9aAU7jに退避し拡張更新・再起動後のedit_batchを確認。
- ./swift-local build と ./build.sh、codesign --verify --strict 成功。新版Companion起動と61178待受確認。XCTestのない環境でswiftcの代替アサーションによりRollEditorTestsの6件を実行。非表示AppKitで単音操作・取消、ブラシ4音、2音選択・複製・移動・伸縮・強弱・消去の送信内容を確認。960×500、2音のオフスクリーン描画100回で中央値1.56ms、95パーセンタイル1.99ms。実画面のfpsとは区別する。
- 実機New 1の合成1音クリップでSwiftモデルから4音入力、移動、伸縮、複製、強弱、8音消去、Undo 1回とRedoの読み戻しを2周確認。MCPで三連符和音の複製、旧版拒否と無変更を確認。元の版を照合して検証クリップを削除、MIDIクリップ0件。保存なし。残検証はPROGRESS.md。

## Companion ピアノロール Phase 3（2027-01-01）
- 完了。CompanionのApp、CompareModel/Panel、RollEditor/Changes、PianoRoll、テスト、各説明書とBitwig MCPのBitwigArrangementReader/Midi、SelectionTest、READMEを更新。比較B／単体のゴースト、ループ元1周期、比較モードのノブ4〜8を実装。既存のコントローラースクリプトをそのまま利用。
- Gradle test bwextension 175件成功、旧版はbitwig-mcp/build/pre-piano-roll.foFH4Sに退避し配置cmp一致。Bitwig再起動後、New 1の検証用空4拍クリップで2拍ループの境界超過拒否、4音→反復8音、複製・消去・Undo/Redoを確認。空4拍・ループ無効に戻し検証前の版と一致。保存なし。
- 最終整理で参照元と別プロジェクトの入力・履歴保護を共通化し、比較の終了とピアノロール終了を分離。./swift-local build、swiftc代替チェック9件と比較2件、node Tests/controller.cjs、非表示AppKitの描画位置・濃さ・保護・ジェスチャ、./build.sh、codesign --verify --strict、git diff --check成功。新版Companionの61178待受確認。物理ノブとXCTestはPROGRESS.mdに残す。

## Companion ピアノロール Phase 4
- 完了。App、CompareModel、CompareScale、CompareTransport、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。比較と監視処理を共通化し、独立接続の再生線、自動追従、主音とスケール背景を追加。実機でNew 1の空クリップ、C Major、再生中の9位置、停止後0拍、クリップ不変を確認。
- 最終整理で追従位置を分離。中央から6拍へ進むと表示内のため追従せず、先頭から直接6拍へ移ると末尾で制限されることを確認。./swift-local build、swiftc代替11件、非表示AppKitの中央・末尾・追従オフ・色・ゴースト・編集、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受確認。実機コントローラーとXCTestは未確認。

## Companion ピアノロール Phase 5
- 完了。ClipComparison、RollChanges、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。⌘B、内部コピー・切り取り・貼り付け、目盛り指定、矢印移動、左端伸縮、M、分割を実装。貼付の対象は取得可能な基本属性に限定。
- 最終整理でコピー時の属性継承を簡素化し分割線・貼付位置を明示。./swift-local build、swiftcの代替アサーション13件、非表示AppKitのマウス・キーボード送信、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受確認。Bitwigは選択先が4音のため読取のみ。実機残検証はPROGRESS.md。

## Companion ピアノロール Phase 6
- RollTransform、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。レガート、クオンタイズ、等分割、比例伸縮、時間・音程反転と確定前の表示を実装。実機の4音は6種の表示用データ作成と取消後に版・内容一致。実機書込は未実施。
- 最終整理で選択変更時の破棄とスナップ変更時の再計算を追加。./swift-local build、swiftc代替15件、非表示AppKitで操作ロック・Esc・範囲外拒否・Return一括送信・既存操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受確認。実機残検証はPROGRESS.md。

## Companion ピアノロール Phase 7
- 完了。RollTransform、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。ストラム、ヒューマナイズ、ベロシティ幅と増減、音長倍率と加減をプレビューに統合。実機は選択4音のプレビューと取消後に版と内容一致。初期設定でストラム、ベロシティは変化なし。書込なし。
- 最終整理で強弱単独時の時間保持と状態案内を改善。./swift-local build、swiftc代替18件、非表示AppKitの4設定欄・Esc・強弱の一括送信・既存操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受確認。残検証はPROGRESS.md。

## Companion ピアノロール Phase 8
- 完了。RollHarmony、RollEditor、RollChanges、RollTransform、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。音階スナップと選択音補正、11種の固定スタンプとダイアトニック2種、転回、コード表示を追加。実機はC Major、既存4音で補正プレビューと取消、版と内容一致。和音なしのため転回は無変更。書込なし。
- 最終整理で試聴重複の削除、転回0の案内と入力中の和音名を調整。./swift-local build、swiftc代替20件、非表示AppKitでコード入力・補正・ドラッグ・既存操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受を確認。残検証はPROGRESS.md。

## Companion ピアノロール Phase 9
- 完了。RollTimeline、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLL更新。タイムバー、区間ループ、縦横・範囲ズーム、単音スクラブを実装。New 1の既存4音は無変更。実機で2回検証し、各回1〜2拍（0起点）の折返し、停止、元のループ無効・0〜8拍への復元、検証用seekで元の再生位置に戻したことを確認。
- 最終整理で外部変更拒否・ズーム倍率・再生状態の型を調整。./swift-local build、swiftc代替23件、非表示AppKitの逆向き区間選択・スクラブ・ズーム・全体表示・従来操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受確認。物理入力と音声の実測は未確認。

## Companion ピアノロール Phase 10
- 実装・導入完了。CompanionのApp、RollEditor、RollTimeline、PianoRoll、Peaks、Waveform、RollLayers、RollExpression、RollEditorTests、README、PIANO_ROLLを更新。複数ゴースト、音声背景、選択中の編集先切替と5種のノート表現。MCPのBitwigArrangementReader/Midi、BitwigArrangerExpression、ArrangementMidiEditTool、ArrangerExpressionTool、ArrangerExpressionRequest、SelectionTest、READMEに複数選択と表現の版照合を追加。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 176件合格。build/pre-phase10.EbwrcIへ退避、配置・cmp・再起動後に実機で同一トラックの2クリップをSwiftで切替。両方の5種を読み取り、許可された2番目のPanのみ+25%→読戻し→空へ復元。両方のPan、ノート情報一致。プロジェクト保存なし。
- 最終整理で背景・表現ファイル分割、近傍1点の削除と参照以外の初期選択を追加。./swift-local build、XCTestなしのためswiftc代替24件、AppKitで合成ステレオ波形・ゴースト重複防止・既存操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。新版起動と61178待受確認。別トラック実機とPan以外の書き込みは未検証。

## Companion ピアノロール Phase 11
- 実装・導入完了。設計書の続きとして選択和音のアルペジエーターを追加。RollTransform、RollEditor、RollChanges、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。4方向、1〜4 oct、ゲート、スナップ、⌥A、元音不足・衝突時の適用停止を実装。
- 最終整理で展開後の音域順、スナップ再計算とコード再解析の条件、音域警告を調整。./swift-local build、XCTestの代わりにswiftcで26件、非表示AppKitで⌥A・スナップ・Esc・Return・一括送信、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check合格。新版の61178待受確認。実機は各1音の2クリップで1/32・2 octの2音プレビューと元データ一致を確認。プロジェクト変更なし。

## Companion ピアノロール Phase 12
- 実装・導入完了。RollTransform、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLL更新。選択ノートのスイング（⌥S）、基準点、25〜75%、プリセット、補助線、アルペジエーターのゲート連動。最終整理でペア計算をRollSwingに集約、キー判定を簡素化、範囲外テストを追加。
- ./swift-local build、XCTest代替swiftc 29件、非表示AppKitで⌥S・スナップ・Esc・Return・一括送信と従来操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機の選択2件各1音で1/16・60%のプレビューと再取得一致を確認。書き込みなし。新版で61178待受を確認。

## Companion ピアノロール Phase 13
- 実装・導入完了。RollSelection、PianoRoll、RollEditorTests、README、PIANO_ROLL更新。鍵盤音域、⇧⌘の矩形・音域反転、⌘I、指定区間、同属性、最高・最低・偶数発音・ミュート・スケール外の選択を追加。
- 最終整理で選択対象の共通化、音域の表示、選択ドラッグ中の不要な衝突検査省略。./swift-local build、XCTest代替swiftc 31件、非表示AppKitで選択・反転・取消・加工中のロック・書込と試聴なし・従来操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機で各1音の2クリップを読み取り、最高音と反転結果、再取得一致を確認。新版起動と61178待受確認。

## Companion ピアノロール Phase 14
- 数値編集を実装・導入。RollProperties、RollChanges、RollEditor、RollTransform、PianoRoll、RollEditorTests、README、PIANO_ROLL更新。⌥P・ダブルクリック、選択先頭と最低音を基準とする移動、長さ、強弱、リリース、チャンネル、ミュートを追加。既存拡張を使用。
- 最終整理でキーと表示定義を統合し、入力欄を最新設定の個別フィールドに接続。./swift-local build、XCTest代替swiftc 34件、非表示AppKitで起動・複数欄の連続指定とクリア・無効値・取消・一括反映と既存操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機2件各1音の値とVEL/OFFプレビュー、再読取一致を確認。書き込みなし。新版起動、61178待受確認。

## Companion ピアノロール Phase 15
- 実装・導入完了。RollTransform、RollChanges、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。⌥G、隣接音の結合、許容間隔、先頭または最大VEL、末尾リリース、先頭の更新と後続削除を一括処理。最終整理で警告に削除数を表示し、レーン別判定・末尾リリース未取得時の先頭値維持を整理。
- ./swift-local build、XCTest代替swiftc 38件、非表示AppKitで結合・取消・適用拒否・選択変更・一括送信と既存操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機の選択2クリップ各1音は結合不可で送信なし、再取得一致。新版起動と61178待受確認。実機での結合書込は未検証。

## Companion ピアノロール Phase 16
- 実装・導入完了。RollTransform、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。⌥Vで4種類の強弱カーブ、開始・終了、適用量、左右反転、VELのShiftドラッグ直線入力とガイド。最終整理で表示座標の共通化、描画用の範囲保持、従来の手描き補間を確認。
- ./swift-local build、XCTest代替swiftc 41件、非表示AppKitで起動・取消・確定・逆方向・引き返し・選択と従来操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機では各1音の2クリップで適用不可の案内と再読取一致。書き込みなし。新版起動と61178待受確認。

## Companion ピアノロール Phase 17
- 実装・導入完了。RollTransform、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。⌥Rで1〜32回のフレーズ反復、フレーズ長・スナップ倍数・区間長、移調とVEL増減を追加。最終整理で⌘Bの間隔計算を共通化し、スナップ有効条件、追加数、上限超過時のコード解析を調整。
- ./swift-local build、XCTest代替swiftc 44件、非表示AppKitで起動・スナップ・区間・取消・一括複製と従来操作、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機は各1音の2クリップで0.5拍ごとに3回、+2半音・VEL−8のプレビューと送信前のcopyのみの差分・再読取一致を確認。書き込みなし。新版起動と61178待受確認。

## Companion ピアノロール Phase 18
- キーボードのステップ入力を実装・導入。RollStep、RollEditor、PianoRoll、RollEditorTests、README、PIANO_ROLLを更新。最終整理で末尾の戻し、入力中のスタンプとコード再解析、送信準備失敗時の下書き保持を調整。
- ./swift-local build、XCTest代替swiftc 47件、非表示AppKitと模擬MCPで和音・延長・休符・戻し・試聴停止・取消・一括適用、node Tests/controller.cjs、./build.sh、codesign --verify --strict、git diff --check成功。実機4音のクリップで2音追加の下書きを生成し再取得一致。新版起動と61178待受確認。実書込は未実施。

## Prism XT 初期構築（2027-01-01）
- 完了。vst/prism xt に Surge XT 1.3.4 を取得。README.md、.gitignore、setup.sh、build.sh、prism.patch、juce-macos.patch で再現。macOS SDK 26向けにJUCEを調整。独立ID、付属データ、専用ユーザーフォルダを設定。
- ./setup.sh 再実行、./build.sh Release arm64、codesign --verify --strict、build/check による GetPluginFactory の Prism XT とクラスID確認に成功。ブロッカーなし。再ビルドは ./build.sh。インストール、Bitwig実機試験、Supersaw拡張は対象外。

## Bitwig MCP 制作機能1〜4（2027-01-01）
- 完了。DeviceInventory、NativeDeviceParameters、BitwigNativeParameter、BitwigApiFacade、BitwigArrangementReader、ArrangementController、UtilityDeviceTool、McpServerManager、README とテスト2ファイルを更新。ネイティブ一括編集、選択に依存しない名前・ID挿入と track_select、即時音量・パン設定と再取得、標準 macOS 音源一覧を実装。
- JDK 21 で ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全186件成功（新規10件）。git diff --check 成功。旧版は ~/.bitwig-mcp/before-device-tools.2vbwbH に退避。修正版導入後に実機再起動、cmp 一致。
- 専用プロジェクトで自動改名後の一括挿入と先頭追加、音量・パン、リモート操作、3/16 と Mix、Reverb 3値の変更と Undo、オートメーション競合と外部音源の拒否を確認。内蔵152件、VST3 7件。検証タブは保存後に閉じ、空プロジェクトに戻した。既存曲は未変更。残作業なし。再検証時は README の例を新規トラックで実行。

## Prism XT Phase 1〜10 初版（2027-01-01）
- vst/prism xt/PLAN.md、README.md、prism.patch、prism/*.h、prism_mcp.py、tests/、.gitignore。Prism Saw、6層、マクロ、EASY・EXPERT、Smart、FX、Motion、MCP、計測、4音色と比較を順次実装。従来経路は切替式。
- ./setup.sh、cmake --build build --target surge-xt_VST3 --parallel 6、codesign --verify --strict、build/check、clang++ tests/dsp.cpp、python3 tests/test_mcp.py、python3 tests/panel.py、Pedalboard 0.9.17 tests/host.py 成功。122項目、状態復元、44.1/48/96kHzの4音、停止後減衰を確認。パッチ一致。GUI自動操作はタイムアウトし、JUCE直接描画とコールバックで補完。
- 実機検証はPROGRESS.md参照。インストール、コミット、プッシュなし。

## Bitwig MCP 制作機能5〜8 実装と導入（2027-01-01）
- BitwigDens8、SynthEdits、SynthTool、SynthFactory、PresetRecommendationTool、DeviceInventory、build.gradle.kts、tools/build_dens8_catalog.py で104項目＋EDGE・4マクロ、Supersaw、DENS8とPHAZ6の推薦を実装。
- BitwigArrangementReader、ArrangementController、SampleAudio、TrackMeter、PresetWavMeasurements、DrumKit、ProductionTool、UtilityDeviceTool、McpServerManager、tools/bitwig-mcp.py と README に単独出力、解析、キット配置と使用例を追加。
- SynthFactoryTest、SampleAnalysisTest を含む ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は192件成功。テストの停止状態取得の検証漏れを修正。git diff --check -- bitwig-mcp 成功。実インデックスの909全7役を一時領域でPCM化し音声を測定。New 4でDENS8の公開ラベルを照合。旧版は before-device-tools.LEfIHr に退避、新版は導入済みでcmp一致。作業中に別件コミット40d1c42に実装が含まれた。実機往復はPROGRESS.mdに継続。

## PHAZ6・DENS8 CLAP（2027-01-01 完了）
- 既存CLAPターゲットを両build.shの通常ビルドと署名に追加。DENS8 CMakeLists.txtで両形式に音色を同梱。ビルド変更は並行作業の40d1c42に含まれた。両README、DENS8 UPSTREAM.mdに出力先を記載。
- bash -n、vst/phaz6/build.sh、vst/dens8/build.sh 成功。両形式のcodesign --verify --strict、obxf-tests 158件成功。diff -qrでDENS8の621音色一致。
- 一時CLAPホストでID・パラメーター取得、48 kHz、256フレーム、MIDIノート60の発音を確認。audio.phaz6.synth 303項目、audio.phaz6.dens8 143項目。残作業・障害なし。インストール・Bitwig実機確認は対象外。

## Prism XT 導入・Bitwig 実機試験（2027-01-01）
- 完了。vst/prism xt/prism.patch、build.sh で JUCE の moduleinfo.json 生成と生成後の署名を追加。最初の導入物は build/previous.K58lFd に退避。ユーザー用 VST3 と成果物の diff -qr、codesign --verify --strict、plugin_inventory と device_insert 成功。
- tests/bitwig.py 'New 5' 0 0 --round-trip で stdio 7ツールと全896値の復元を確認。python3 tests/test_mcp.py 2件合格。専用タブで4音×3回の出力、110 BPM の8分同期、複製再読込後896値最大差4.77e-9を確認。検証タブを閉じ New 4 のエンジンを復帰。既存曲は保存せず。PLAN.md・README.mdに手順と範囲記録。残りは PROGRESS.md。

## Bitwig MCP 5〜8 実機検証（2027-01-01）
- 手動再起動後の144ツールを照合。専用Verify58でDENS8全105項目と4マクロを取得。template:supersaw（29変更・8声）と推薦1位Super-Saw（30変更・6声）の適用と復元を再読込で照合、差分なし。PHAZ6の推薦SYN-LEAD32も選択・復元後の値が一致。
- 合成MIDIを0拍から4拍、DENS8・PHAZ6・Drum Machineへ4・4・8音配置。track_renderとtrack_analyze直接・ファイルの両経路成功。3つの44.1 kHz WAVの統合LUFSは順に−18.8、−22.2、−32.1。ffmpeg ebur128と小数1桁一致、f32leからのピーク・RMS再計算誤差は1e-10 dB未満。
- 909の空トラック初回挿入はバンク反映前のDEVICE_NOT_FOUNDで停止。既存Drum Machineへの7パッド配置は全パス・音量verified、再配置はnote36で書込前に拒否。DrumKit.javaの読取再試行と自動改名対応、SampleAnalysisTest.javaに回帰テストを追加。./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 193件成功、導入cmp一致。旧版退避先 before-device-tools.DpWvUD。

## Prism XT 専用GUI・CPU・オートメーション（2027-01-01）
- 依頼分完了。vst/prism xt/tests/panel.cpp、tests/load.py、README.md、PLAN.md。python3 tests/panel.py で createEditor と JUCE ドラッグ成功。Bitwig 上でユーザーが Size 0.224 へ変更し、MCP とホストで一致。他895項目不変。専用ウィンドウの自動操作は不可。
- 実再生44.1 kHz/512で24音・32声、Smart 有効21.2%、無効61.4%。Pedalboard の tests/load.py では96 kHz・Smart 無効125.6%。GUI操作後の停止時負荷は PROGRESS.md に記録。
- arrangement_track_automation の hold と linear を MCP、track_render の波形、再読込後の全5点で確認。検証用コピーのみ保存し、Verify58 のエンジン・選択・停止位置を復帰。git diff --check 成功。導入VST3は変更なし。

## PHAZ6・DENS8 CLAP 導入と Bitwig 検証（2027-01-01 完了）
- ユーザー用 CLAP に ditto で新規配置。diff -qr、codesign --verify --strict、plugin_inventory、device_insert、engine.log で両製品確認。検証用 New 2 の各トラックに MIDI 60 を1拍、track_analyze で4拍を測定。PHAZ6 −17.67、DENS8 −6.33 dBFS。手順は .agents/bitwig-mcp.md に追記。
- 別作業で Kit8Check が開かれたためタブ切替を中止。New 2 は未保存で残し、試験用のため保存不要。導入・発音確認の残作業なし。

## Bitwig MCP 8 修正版の実機再確認（2027-01-01）
- 再起動後に144ツールと導入済み拡張のcmp一致を確認。専用Kit8Checkのエンジンを有効化し、空のInst 1にdrum_kit_build（style 909、genre Trance、140 BPM、Em、dry_run false）を1回実行。21.13秒でinserted・verifiedともにtrue。自動改名後のDrum Machineは1台。
- drum_machine listとdrum_pad_sampleで独立に再取得。36/38/39/42/46/49/51は各1デバイス、有効、7件全てパス・音量一致。検証用プロジェクトを一時領域に保存。変更は進捗と知見のみ。残課題なし。

## PHAZ6・DENS8 VST3 版の削除（完了）
- ユーザー用 VST3 の両製品をゴミ箱へ移動。test で移動元の不在と移動先の存在、codesign --verify --strict で両 CLAP の署名を確認。システム用 VST3 に同名なし。残作業なし。

## Prism XT CLAP ビルド（2027-01-01）
- vst/prism xt/build.sh の既定を CLAP に変更、VST3 は明示指定。prism.patch で Surge 専用の直接処理・flush を JUCE 経由に変更し、ボイス情報と上流のプリセット探索を無効化。リセットに Prism を追加。README.md と tests/clap.cpp に確認手順を保存。
- ./build.sh 成功。Release/CLAP/Prism XT.clap は arm64。codesign --verify --strict 成功。git -C surge diff --check -- src、パッチ一致と逆適用チェック成功。親リポジトリでの diff --check は生成パッチの空行の文脈記号を検出する。
- clang++ でビルドした build/check-clap 成功。local.bitwigproductiontools.prismxt、PX 122件、Output 0.650 復元、48 kHz / 256 samples で MIDI 発音、offset 128 からの消音、音量復帰、ノートオフ確認。ビルド依頼のためインストールと Bitwig/MCP での CLAP 試験は未実施。既存 VST3 は維持。

## Prism XT 表示・音源負荷の原因調査（2027-01-01）
- vst/prism xt の tests/panel.py --gui-load と tests/gui_load.cpp で同一プロセス2回開閉。前後とも毎秒24回描画、試験中のみ不透明指定で背面0、開いた直後の約30%から約14%に低下。python3 tests/panel.py も Panel OK。
- clang++ -O3 -std=c++17 tests/dsp_load.cpp -o build/dsp-load && build/dsp-load で24音32声 Smart 無効は1560反復、48/96 kHz で64.88/125.30%。声ループ省略、オクターブ停止、診断用コピーのみexp2近似を比較。PLAN.md に詳細と再現手順を記録。git diff --check -- PLAN.md tests/panel.py 成功。製品変更なし。調査完了。

## Prism XT VST3 版の削除（2027-01-01）
- 識別子を確認してユーザー用プラグイン、Release、旧版の Prism XT.vst3 と VST3 専用中間物をゴミ箱へ移動。プロジェクトと設定は維持。
- vst/prism xt の build.sh は SURGE_SKIP_VST3=ON、VST2 SDK 無効、CLAP のみ。tests/panel.py は CLAP リンクへ移行。README.md に旧版用の検証と専用 MCP の制限を明記。
- ./build.sh 成功。./build.sh VST3 は終了2。find で標準プラグイン先と作業先に Prism XT.vst* がないこと、CMake に VST ターゲットがないことを確認。codesign --verify --strict、build/check-clap（122項目・保存復元・発音）、python3 tests/panel.py、git diff --check -- README.md build.sh tests/panel.py 成功。CLAP の新規インストールや既存曲の移行は行っていない。

## PHAZ6・DENS8 MCP CLAP 対応（完了）
- SynthPlugin、SynthParameters、PluginGuard、DeviceInventory、両音源の判定と応答・単体テストを更新。並行コミット680d79fに含まれた。Gradle test bwextension 194件成功。build/before-clap.X6cNgG に退避後 installDevExtension、cmp 一致。再起動なしで新版の反映を実測。
- New 5 で両製品を名前と形式で挿入。plugin_status・inspect と別製品拒否、check_bitwig_edits.py、check_bitwig_mcp.py、check_bitwig_view.py、check_bitwig_factory.py 成功。303件と143件を復元。両方の試聴メーター、PHAZ6の1056音色検索と4音色往復、DENS8の105音色項目・4マクロ・32経路と実効値、3モード切替を確認。検証タブを閉じ直前のタブとエンジンを復帰。README、音源別 docs/bitwig-mcp.md、知見を更新。残作業なし。

## PHAZ6・DENS8 CLAP 専用ビルド（完了）
- 両 build.sh、PHAZ6 source/CMakeLists.txt、DENS8 CMakeLists.txt を変更しデスクトップは CLAP のみ。DENS8 iOS 独自設定は維持。従来の別形式出力と専用中間物は phaz6/build-backups/previous-formats.5fnSfF、dens8/ignore/previous-formats.go4PcE に退避。両 README と DENS8 UPSTREAM を更新。
- bash -n、両 build.sh、cmake --build の _All と help、git diff --check 成功。Release 配下は CLAP のみ。DENS8 obxf-tests 158件成功。vst/common/test-clap.sh と clap-smoke.cpp を追加し、phaz6 / dens8 両方で署名、ID、303/143項目、44.1・48 kHzの発音を確認。DENS8音色も一致。インストール先変更なし。残作業なし。

## ルート README のプラグイン案内（2027-01-01）
- README.md に DENS8・PHAZ6・Prism XT の用途、macOS 向け CLAP 形式とビルド手順へのリンクを追加。python3 で追加リンク11件のパス・見出しを照合し、git diff --check -- README.md も成功。残作業・障害なし。

## Bitwig MCP 制作機能9〜10
- 元ロードマップの9 サイドチェイン・ミックス支援、10 バッチ操作・状態復元を実装。競合検出、音量提案・適用、キック入力、変更前保存・復元、失敗時復旧とA/Bを検証し制約を記録する。既存差分は維持。まず経路と保存方法を調査。
- BitwigのSidechainComponent.setSourceと実機のDynamics／Compressor+のパラメーターを確認。専用MixCheck910を作成。チェーンは.bwpreset列として退避し、空トラックに復元する方針。
- MixModel、MixSession、MixToolなどに13ツールを接続。スペクトル基音推定、チェーン退避と空トラック復元、A/Bと競合回避付き復元を実装。ビルド開始。
- 別件CLAP変更の新しいreadExternal引数に対応。ビルド・導入（退避VbOJYE）と手動再起動後157件確認。DynamicsとCompressor+の経路、低域競合・−20 LUFS、A/Bと復元、DENS8、solo/mute、楽器arm、再生位置、音声arm失敗時の復元を確認。チェーン復元は順番・37項目一致も名前が連番となるため修正する。
- chain.jsonに表示名・有効状態を保存し復元時に照合。MixSessionTest追加。失敗注入・重複・競合・基音・音量制限とスキーマを検証する。
- 完了。BitwigApiFacade、BitwigPresetExport、NativeDeviceParameters、TrackMeter、PresetWavMeasurements、McpServerManager、CLI、READMEも変更。並行作業の781851bに実装が含まれた。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 全200件成功。修正版退避先 before-device-tools.pJoAiZ、導入cmp一致、再起動後157件。git diff --checkとREADME例8件のJSON確認成功。
- 実機でDynamicsとCompressor+の39項目・DENS8の110項目と表示名が復元後に一致。使用済みトラック拒否、Dynamicsの実音変化、2トラック目の失敗時に1件目を復元、パン競合保護、ミュート・ソロ・再生位置一括復元を確認。検証プロジェクト保存後に閉じNew 1を確認。残作業なし。再検証はREADMEの例を専用プロジェクトで実行。

## MORPH の音源候補調査
- FigBug/Wavetable（841805a）、Vaporizer2、Surge XT、Vital を公式 README で比較。curl で前2件の CMakeLists.txt に CLAP ターゲット、GitHub API で FigBug の発音・画面ソースを確認。2 OSC＋Sub＋Noise の FigBug を第一候補とした。調査完了。ビルド・導入は対象外。

## MORPH 0.1.0 CLAP 専用プロジェクトと MCP
- vst/morph に FigBug/Wavetable 841805a の固定取得・独自 CMake・設定分離と同梱リソース・README を追加。共通 CLAP テスト、BitwigMorph、SynthPlugin、DeviceInventory、SynthTool、McpServerManager、check_synth.py、テスト・README を更新。専用5ツールで31項目を扱う。
- vst/morph/build.sh、vst/common/test-clap.sh morph / phaz6 / dens8 成功。MORPH は101項目、31項目変更復元、44.1/48 kHz 発音確認。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 204件、python3 -B -m unittest test_check_synth 7件成功。作成と単体検証完了。インストールとBitwig実機検証は未実施。

## Bitwig MCP 制作機能11〜14 実装・導入
- MidiBatchとAutomationBatch、PrismSession、Compositionとツール登録、MixSessionの役割別提案を実装。Prismのヘッダーから122項目を生成。18ツールのビルドを開始。
- 開始。直接MIDI生成・一括配置と検査、オートメーション一括編集と生成、Prism XT CLAP統合、役割別ミックスを実装し、合成データのテストと専用プロジェクトで検証、使用例を記録する。並行作業のMorph等は維持。
- 初回 test bwextension 成功。prism_analyze に区間指定時の実音解析を統合し再ビルド。
- test bwextension 全211件成功。旧版退避・導入・cmp成功。Violet Relayが未保存で再生中のため再起動待ち。専用の新規プロジェクトで18ツールの確認を行う。
- bitwig-mcp/README.md に使用例を追加しJSON確認。tools/prism_catalog.cpp 再生成の cmp 成功、git diff --check 成功。CompositionTest 7件含む Gradle --offline --settings-file local.settings.gradle.kts test bwextension 成功。実機検証は PROGRESS.md に継続。

## Bitwig MCP 制作機能11〜14 実機検証完了
- [実装・導入済み](.agents/old/progress.md)。Violet Relay に未保存変更があり再起動待ち。再起動後に tools/list で18件を確認し、専用新規プロジェクトで MIDI直接配置・一括配置の再読込とテンポ、オートメーション5操作、Prism XT CLAPの122項目と音色適用・復元・試聴・区間解析、役割別ミックス提案の適用・復元を検証する。
- 手動再起動後の実機検証を開始。専用プロジェクトで18件を操作し、読戻し・復元確認を完了条件とする。
- 実機 ComposeCheck14 で18件登録、110 BPM維持・4クリップ16音、Prism XT 122項目と9差分の適用復元・試聴・相関、2トラックの音量適用復元成功。新規レーンの自動0拍点により点数不一致を再現。修正再検証する。
- 新規レーン作成後の初期点を取得し、置換時にレーンを空にしないよう修正。test bwextension と導入cmp成功。検証用のみ保存済みを確認しBitwig再起動。
- 12はPrismフィルター30点とmuteの初期点保持、衝突拒否を確認。13は122項目復元を再照合。14の追加検証で+6 dBが6.000000000000001と返り復元拒否を再現。MixModelで読取時のみ1 ULPの端点補正、CompositionTestへ追加。検証用track 2を0 dBに戻し再試験する。
- BitwigTrackAutomation/AutomationBatch、MixModel、CompositionTestを修正。旧版退避、導入cmp、再起動後のMCPで+6 dBと−3.97 dBから両方0へ復元確認。自動化中のPX操作拒否、単独PrismでTranceの9差分と全122項目の復元、note_off、phase_correlation確認。再読込後に3トラック8クリップ32音の時刻・長さ・キー・強さ、110 BPM、30点を確認。ComposeCheck14保存済み。MORPH契約テストの一時失敗後、Gradle --offline --settings-file local.settings.gradle.kts test bwextension 再実行で全213件成功。並行変更のPX FX Pluck追加版123項目は今回の実機対象外。

## PLUCK 共通化・専用 MCP 対応
- vst/common/Pluck.h に PHAZ6 の処理を移し、Prism Saw の FX 末尾と MORPH 0.2.0 の ADSR に発音ごとのステレオ処理を追加。3製品の MCP セッション・ツール、Prism カタログ、テスト、各 README と操作文書を更新。
- 各 build.sh と vst/common/test-clap.sh phaz6 / prism / morph 成功。3台で発音・20と80の保持音差・保存復元。旧 PHAZ6 と44.1/48/96kHzの合成信号を比較してモノ一致。Prism の tests/dsp.cpp、clap.cpp、panel.py（旧122項目復元含む）と MORPH のオフスクリーン描画を確認。Gradle のXML出力失敗後、JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test --rerun bwextension で213件成功、git diff --check 成功。導入・Bitwig 実機操作は未実施。

## PLUCK 3台の実機導入
- 旧2台と拡張を ~/Library/Audio/PLUCK-tshf1o_p にバックアップし、ユーザーCLAPフォルダにPHAZ6・Prism XT・MORPH 0.2.0、ExtensionsにBitwigMCP.bwextensionを導入。codesign --verify --strict 全台成功。並行開発中の0.3.0は使わず署名済み0.2.0を導入。
- 再起動後に MCP tools/list、plugin_inventory、project_manage new、device_insert、専用 inspect/plan/apply/revert、plugin_parameters で New 2 の3台を検証。0→35→0、0→80→0 の全6回でPLUCKのみ変更、復元競合なし、303/898/102項目が完全一致。未保存の検証用タブを残した。残作業なし。

## Bitwig MCP 制作機能15〜24 実装・導入
- 独立Gradleビルド test bwextension 219件成功、CLAP情報追加後も219件成功。旧版退避・導入cmp成功。New 2未保存のため再起動待ち。FinishingToolの24件の登録と専用プロジェクトでの実機確認が残る。
- Production、ProjectAssets、BitwigArrangementMidi、DeviceInventoryを接続。既存ProductionToolと同名で初回ビルドに失敗、元のクラスを復元して新規FinishingToolに改名。全体ビルド再試行中。
- 並行ビルドとテスト結果XMLが競合。出力先を独立させて再検証。
- 前回の改善案の残項目を特定し、一括実装、テストと使用手順の確認を行う。並行中のPLUCK等の変更は維持。
- 同スレッドのロードマップ15〜24を確認。ProductionToolに24 API定義、MasterAudioにFFmpeg二段処理・音量一致・3形式出力を追加。Bitwig本体のマスター挿入と操作に接続中。
- FinishingTool、Production、MasterAudio、ProjectAssets、BitwigApiFacade、BitwigArrangementMidi、NativeDeviceParameters、SampleTargets、DeviceInventory、McpServerManager、CLI timeout、FinishingTestとREADME。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts -I <独立buildDirectory指定> test bwextension。219件成功。合成PCMの音量調整・A/B・形式変換・推薦、素材同名衝突、キャンセル判定、スキーマ確認。READMEは18例のJSON確認、git diff --check成功。実機検証はPROGRESSに継続。

## Bitwig MCP 制作機能15〜24 実機検証完了
- マスター実名補完を導入し3台の順序と設定変更成功。バンドルの3形式・MIDI・素材・別名保存を照合。3.25拍から別区間を2トラック連続で書き出すと開始位置が残り、復帰の非同期反映待ちを追加。
- 24件登録、MIDI6クリップ複製と8音の移調、マーカー、2宛先Dynamics接続、キャッシュ3件・1件再生成・キャンセル確認。EQ+の表示名が空のため中断を再現し、実体名で補完。ホスト再スキャンは非公開。
- 再起動後の24件を実機検証開始。専用プロジェクトの編集・出力・読み戻し・キャンセルと、発見した不具合の修正再確認が完了条件。
- [15〜24 実装・導入済み](.agents/old/progress.md)。稼働中は旧版でMORPH検証と並行中。再起動後にFinishingToolの24件をtools/listで照合。専用プロジェクトでマスター挿入・値設定、ステムとキャッシュ再利用、ジョブ、複数サイドチェイン、曲構成、サンプル収集、バージョン保存、バンドル、再スキャン可否を実機確認する。
- Production.java の master と bounce を修正。JDK21 Gradle --offline --settings-file local.settings.gradle.kts -I <独立出力用init> test bwextension 219件成功。旧版退避・導入cmp・Bitwig再起動。tools/list 204件中24件を専用FinishCheck24と-v2で実行。マスター3台・設定、Dynamics接続2件、キュー、MIDI複製移調、試聴3音源の順位、プラグイン情報と欠落検出を確認。
- 目標−14 LUFSで実測−14.07 LUFS、−1 dBTP。A/Bは各−18.95 LUFS。project_export_bundle は5/5、cmpで保存版と素材一致、fileでMIDI 3トラック、ffprobeで3形式44.1 kHz stereo。再起動後にもチェーンとサイドチェイン一致。再生位置3.25拍の復帰は単体・2トラック・マスター・キャンセル・無音区間で確認。最後に先頭に戻して検証用を保存。git diff --check 成功。
- 本体再スキャンの公開操作はなく host_rescan_unavailable を確認。ローカル再検出と区別する。素材はコピーのみで参照の自動更新は対象外。

## Goa Trance 制作後の Bitwig MCP 改善候補（調査完了）
- 制作時の操作と README、FinishingTool.java、稼働中の tools/list を照合。204件、続きなし。arrangement_expand、mix_analyze_sections、music_preview、master_finalize の4件は稼働一覧に未掲載。導入ファイルと build/extensions の cmp は一致、unzip -p と strings で双方に4名称を確認。未反映の原因は未確定。
- 改善候補は公開機能の差分診断、複数クリップの安全なノート差し替え、複数区間の比較試聴。既存の automation_batch_set 等を確認。実装・再起動・曲の編集は対象外。残作業・ブロッカーなし。追跡時は再起動前後の tools/list を比較する。
- 変更は PROGRESS.md の一時記録と .agents/old/progress.md、.agents/bitwig-mcp.md の知見。git diff --check で確認。

## Bitwig MCP 0.22.0 Phase 1〜3 実装・配置
- bitwig-mcp/tools/bitwig-mcp.py doctor で再起動後の0.21.0に先の4件を含む208件、FinishingTool 全28件を確認。0.22.0 配置後には未反映の追加8件を検出。
- gradle.properties、FinishingTool、Production、Rhythm、BitwigArrangementMidi、MixVersions、SectionComparison、FinishingTest、ProductionEditsTest、README、tools/PRODUCTION_EDITS.md を変更。複数クリップ差し替え、リズム処理5種、保存済み曲の名前付き版管理、複数区間A/Bを追加。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は229件成功、失敗・スキップ0。合成WAV連結、逆順復元、別表記の同じフォルダーへの復元を検証。旧版は build/before-phase123.LW7cH8DU に退避。最終版と配置先は cmp 一致。通常終了がキャンセルされ、再起動後の動作確認を PROGRESS.md に残した。

## Bitwig MCP 0.22.1 Phase 1〜3 実機検証完了
- 0.22.0 でリズム5種、複数クリップ差し替え、ミックス保存復元を実機検証。検証専用の2クリップで競合と境界越えの拒否、指定外の保持、Undo 1回で原状復帰、テンポ不変を確認。別名復元で保存ファイル一致、フェーダー−6 dB、パン左20%、Peak Limiter +2 dBに復帰。
- 0.22.0 の区間比較で処理停止。同梱 Java 27 で AudioSystem の NoClassDefFoundError を再現。MasterAudio.java、SectionComparison.java、gradle.properties、README.md、tools/PRODUCTION_EDITS.md を更新。FFmpeg concatとSampleAudioを使う0.22.1で修正。旧版は build/before0221.WNc2Wu6U に退避。
- JDK 21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 229件全通過。配置cmp一致。再起動後 doctor 0.22.1、216件、対象36件の不足0。同梱JVM単独と稼働MCP両方で合成48kHz WAV 2区間×4モードの比較成功。6秒288000フレーム、個別PCM連結と一致、各ペア差0.1 LU以内。同期添付一致・非同期完了・上書き拒否を確認。git diff --check 成功。残作業なし。

## Bitwig MCP 0.23.0 Phase 4〜6 実装・配置完了
- 区間の同時帯域エネルギー分析 Masking、SampleAudio.Frames、TrackMeter のピーク位置・クレスト・モノ合成、MasterFinalize の16拍試験と全体検証・ピークA/Bを追加。
- SynthBank の4機種6操作と DrumPattern、ArrangementMap と arrangement-map.html を追加。BitwigPresetAudition と McpServerManager で既存ロード待機と排他を共有。Production、FinishingTool、CLI、gradle.properties、README、tools/PRODUCTION_SUITE.mdを更新。新規9ツール。
- ProductionSuiteTest、FinishingTest、StudioWorkflowTest。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension は233件全通過。Bitwig同梱Java 27で合成90Hzの重なり1.0、試聴 -18.05/-17.95 LUFS、全体マスター合格・比較WAV・ドラム16発・HTML出力を確認。node --check と簡易DOMでクリック・検索・区間選択、CLI py_compile、git diff --check 成功。
- 旧版を bitwig-mcp/build/before023.TaBA5tKc に退避し配置。cmp一致、doctor のdefault_install_matches_build=true。稼働版は0.22.1のため、再起動後のホスト検証はPROGRESS.mdに継続。

## FM-4 機能確認（2027-01-01）
- 指定動画と現行MCPの対応範囲を調査。実装・テスト・接続可能なら読み取りで確認し、未確認点を区別して報告する。
- 稼働0.25.0、list で5件確認。FM-4専用テストは検索で該当なし。動画の4章と実装を照合済み。
- 完了。YouTube Q67bKaX_4Bo の英語字幕を確認。project_snapshot、list_tracks、device_chain_list で楽器トラックにFM-4なし。Polymer に対する4種の list が INVALID_PARAMETER を返した。挿入・試聴・保存は対象外。変更は進捗と .agents/bitwig-mcp-fm4.md のみ。残作業なし。

## FM-4 動画4音色のMCP拡張（2027-01-02 完了）
- 目的・完了条件：不足する経路・Stack・FX・LFOを実装し、テスト、導入、専用プロジェクトで4音色の実機検証。既存Polymer等の差分を保持。
- project_manage new 直後にBitwig終了。未保存内容の破棄操作なし。javapでNEz、Vgr、Classic LFO UUIDを確認。拡張ビルド後に起動して状態確認。
- Fm4Patch、UtilityDeviceTool、登録・Controller・Reader、Polymer/NativeDeviceParameters共通処理を変更。list/set/route/stackをビルド・検証する。
- 初回Gradle test bwextension成功。旧拡張 /private/tmp/FM4-MCP-backup.PY6xD3FZ。起動後の空New 1を専用FM4 Labとして保存。4トラックにFM-4。AEG→Filter・Stack4→Pitch・Classic LFO追加・Ladder一覧を確認。mode/polyphony追加後に再ビルド。
- 追加テスト込みGradle成功・配置。実機 polyphony=1、Classic LFO polyphonic=true/false、ADSR→Classic LFO Depth→OP4を確認。tools/fm4_voices.py に4音色設定・独立読戻しを追加。
- 262テスト成功。合成2音×4を0/12/24/36拍に挿入しtrack_render・track_analyze成功、Musicへ検証用コピーと試聴WAVを保存。空トラック4つからbuildも成功。負深度と解除、循環拒否確認。共有経路のエラー名polymer_patchを修正する。
- Fm4Patch のエラー名修正、モジュレーターなしの保護、doctor と --verify-only を追加。最終ビルド・再読込検証へ。
- 最終確認：./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 262件、tools で python3 -B -m unittest test_fm4_voices test_polymer_bass 6件、git diff --check 成功。Fm4PatchToolTest、test_fm4_voices、README、.agents/bitwig-mcp-fm4.md 更新。doctor 242件、missing空、配置一致、稼働機能一致。循環拒否の operation は fm4_patch に修正済み。
- FM4 - Four Voices を別ファイルとして開き、最終拡張で155値、80セル、13経路、声数、モードを再照合。試聴用連結WAVピーク−4.94 dBFS。動画は字幕を参考にした独自設定で音響一致は判定外。作業開始時のNew 1終了原因と未保存内容は確認不能。機能検証の残作業なし。

## Polymer 3.3 チュートリアル対応（FM-4完了後、完了）
- Polymer.java、NativeDeviceParameters.java、UtilityDeviceTool.java で Pulse、Low-pass、Unison モデル、位相、列挙ラベル、内部FX、変換後の Sawtooth＋Mixer 配線に対応。PolymerTest、PolymerToolTest、README、tools/bitwig-mcp.py、.agents/bitwig-mcp.md 更新。
- ユーザー承認済み別タブ Polymer Tutorial Lab の追加トラック5で Pulse、Pressure、Low-pass LD 12/18/24、Unison 3/16/5と両モード全6種、LFO→解除→ADSR、内部DistortionとVoice Level、OutputのdB指定を検証。Poly Grid変換後に配線3本と再追加の拒否を確認。コピーは未保存、元曲の編集なし。
- JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 266件成功、tools/ で python3 -B -m unittest test_polymer_bass test_fm4_voices 6件成功。配置後 cmp 一致、doctor 0.25.0、242ツール、missing空。既存拡張を before-polymer.joPhhc に退避。git diff --check 成功。残作業・障害なし。再検証は README の Polymer 例を空トラックで行う。

## FM-4・Phase-4 動画 adDDTu4lOw0
- 目的・完了条件：FM-4の直列変調、複数ADSR、Note FX、Phase-4本体・外部変調・Gridを実装し、専用コピーで読戻しと発音を確認。既存差分を保持。
- 専用コピー Phase FM Lab を起動、Phase-4 91項目・Poly Grid・Instrument Layerの初期状態を確認。PhasePatch、Fm4Patch、Polymer、BitwigNestedDevices、登録とAPI変更。初回ビルド。
- 初回テスト成功、バックアップQkdZIa3E。LAYER/0 Poly Grid＋Tool、LAYER/1 Phase-4、FM-4 Note Transpose・Note RepeatsとDelay+挿入成功。列挙時gZlの未定義メソッドを修正。子モジュレーター操作を追加。
- Audio Rate追加と子のread成功。Grid追加が別リストに入るためgDuへ変更、整数の比率・Formant、親マクロと外部音声選択を実装。新しいコピーで再検証する。
- 実機でPhase-4比率3/2、Formant 2、Grid 2系統で6本の配線成功。Audio Rateの経路照合が不一致。参照先を外側デバイスから実際の子へ変更し照合。
- Grid配線成功。機器本体を指定すると無音、aUU出力端子経由でAudio Rateの差分を確認。PHASE_1は度数指定なので深度の許容範囲を拡張して再試験。

- Audio Rate 0°/160°のRMS -35.16/-32.49 dBFS、マクロ差も確認。phase4_studies.pyの初回はlistがverified=false（読取のみ）で停止。書込のみ検証に変更。新規FM and Phase Studiesにて再実行。

- 新規4トラックで全例を構築・レンダー。Grid出力を-20 dBに調整して再録。保存後の照合、テストと文書を実施。
- 完了。README、tools/phase4_studies.py、bitwig-mcp.py、PhasePatchTest、PhasePatchToolTest、NativeDeviceParameters、BitwigNativeParameter、BitwigArrangementReader、ArrangementController、UtilityDeviceTool、McpServerManagerも更新。機器別action拒否テストの失敗を修正。並行Polysynth差分を保持。
- ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 272件成功。拡張配置後doctor missing空、導入一致。python3 -B -m unittest test_fm4_voices test_polymer_bass 6件成功。選択ガード、git diff --check成功。
- FM and Phase Studies 4例保存再読込・録音。最終版 - 520 Hz でFCFM2 520 Hz、Audio Rate、Grid配線5本、FMルート5件再照合。試聴WAVピーク -10.12 dBFS。動画の数値は近似、完全な音声一致は未評価。再試験はREADME手順で空の選択トラックを使う。

## 動画 EddGS9iEPvU
- PhaseBassTool・登録・doctor・Random・README・phase4_studies.py変更。並行Gradleの出力競合後、テスト出力を分離して276件成功。doctor一致。Phase Bass Checkで各94項目preview不変・apply照合、Hzのみ・centのみを含む4例を録音。Random経路の実機確認を継続。
- 目的は動画の制作手法を既存MCPと比較し、有用な不足を実装、テスト・確認する。並行作業を保持。
- 字幕から音程差とHz差の併用、XY、短いFEGとRandomを抽出。phase4_bassでReese/Donkの事前照合と適用、phase4_patchでRandom追加を実装。
- 完了。PhaseBassTool、PhaseBassToolTest、UtilityDeviceTool、PhasePatch、Fm4Patch、McpServerManager、bitwig-mcp.py、phase4_studies.py、test_phase4_studies.py、README。Gradle test bwextension（テスト出力分離）276件、python3 -B -m unittest test_phase4_studies test_fm4_voices test_polymer_bass 8件成功。Phase Bass Checkで2トラック追加し作成スクリプト実行、半音符同期、Smooth 82%、RandomとFEGの経路、レンダーと保存確認。切替前タブに復帰しdoctor一致。再試験はREADMEのphase4_bass。動画の音は近似。

## Phase-4 F3gEqCgSThk
- 動画の手法と既存機能を比較し、有用な追加を実装・試験して実機で照合する。並行差分を保持。
- 32〜40分のManual Stack Spreadを選択。実機の専用Phase Stack Labで5声、Stack Spreadの16マップ、Manual=4、SOURCEを確認。並行作業用タブへ復帰。
- phase4_stack、phase4_patchのstack_spreadと変調範囲、PhaseStackTest、doctorを実装。Gradleを分離したテスト出力で実行。
- 分離テスト278件成功。専用コピーでプレビュー不変、FILTER_FREQ 12半音・NUMERATOR_2深度4を読戻し、競合拒否と録音差を確認。peaks/harmonicsの作成例を追加。
- 完了。PhaseStack、PhaseStackTool、PhasePatch、Polymer、McpServerManager、UtilityDeviceTool、PhaseStackTest、bitwig-mcp.py、phase4_studies.py、README。Gradle test bwextension（出力分離）278件成功、python3 -B -m unittest test_phase4_studies test_fm4_voices test_polymer_bass 8件成功、git diff --check成功。doctor missing空、配置一致。専用コピーでpeaksとharmonicsの作成、マクロ両端の録音差、Manualと経路を確認。試聴用WAVピーク -7.52 dBFS。検証前のタブとエンジンに復帰。再試験はREADME参照。

## Polymer Melodic Techno Lead zXazxvKotxU（完了）
- FM-4・Phase-4完了を確認。wiki 241 と動画の内容を照合し、未対応操作の実装、テスト、ドキュメント、実機確認を行う。
- 動画日本語字幕の3:38〜6:46とwikiを照合。Scrawl、2台のPolymerを指定するpolymer_layer、子ADSR/LFOと共有FXを検証する。
- polymer_layer、Scrawl対応と子モジュレーター共通処理を追加。別作業のビルドと重なりZIP作成が失敗したため、テスト追加後に再実行。
- 出力先を専用化した test bwextension 276件成功。doctor missing空、配置一致。polymer_lead.py、test_polymer_lead.py を追加しPython9件成功。他の実機試験が終わり次第、専用コピーで実測。
- Polymer Tutorial Lab のtrack 6に2台を挿入しScrawl、ADSR・LFO、Bell Saw、50ctを確認。Low-pass MGのページ移動に追従し、LFO表示1.78を0.25へ対数変換。別タブ切替を検出して書込停止、後で実測とFX試験。
- 完了。Polymer、PhasePatch、BitwigArrangementReader、ArrangementController、UtilityDeviceTool、McpServerManager、PolymerTest、PolymerToolTest、bitwig-mcp.py、README、上記Python2本。track 6 のRateを0.25に修正、存在しないlayer 2を拒否。track 7にpolymer_lead.build(...,fx=True)成功。Noise 60%、Pitch 1、16th note Sync 0.25、Bell Saw 7声50ct、共有Mix 15/16/12%確認。単音60を60拍から配置、track_render＋track_analyzeでピーク−9.95dBFS。コピー未保存。doctor missing空、配置一致、python3 -B -m unittest discover 21件、git diff --check成功。再検証はREADMEの空トラック例。任意カーブとプリセットの再現は対象外。残作業なし。

## Scrawlカーブと共有FXプリセット（完了）
- Wiki 241 のカーブと指定プリセットをMCPで設定し実機で照合。前回の検証コピーを使い、既存差分を維持する。
- Wiki画像で(0,0),(.5,1),(.5,-1),(1,0)とDelay+を確認。Hi Distortion、Smooth Verb、Multi-Compressionをインストール済みパッケージで確認。点列とプリセット選択を実装する。
- 初回ビルド成功。track 6でScrawl 4点を別呼出しでも確認。指定3プリセットは実際の名前とUUID一致。Mix 15%、Delay+ PATTERN=2 Ping L、Reverb log10(2)で2.00sを確認。プリセット名照合とカーブ曲率に対応する。
- ScrawlCurve、Polymer、BitwigNestedDevices、BitwigArrangementReader、ArrangementController、UtilityDeviceTool、McpServerManager、PolymerTest、bitwig-mcp.py、polymer_lead.pyと対応テスト、READMEを更新。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 280件、tools/ python3 -B -m unittest discover 22件、git diff --check成功。拡張退避後配置。doctor missing空、配置と機能一致。
- Polymer Tutorial Lab のtrack 6で曲率0.4/-0.2を往復後に鋸波へ復元。track 8に --fx 一括生成し、4点、名前とUUID、設定を照合。68拍の単音をtrack_render＋track_analyzeで確認、ピーク−5.82dBFS。検証用コピーは未保存。再検証はREADMEの空トラック手順。残作業なし。

## 任意のネイティブプリセット名指定（完了）
- device_nested_insert の3件制限を撤廃し、デバイス照合・同名保護・新規プリセットの実機挿入・回帰試験まで確認する。
- 既存PresetIndexはプラグイン中心。BitwigのFloatDeviceContentsFileFormatとEu1.acJを使ってメタデータを照合し、パッケージとユーザーライブラリを名前検索する。
- 初回ビルド・配置、既存3種とAmphitheatre、Additive PadのUUID照合成功。UUID検索でアプリ内部の波形取込用テンプレートも見えたため、対象を通常のインストール済みパッケージとユーザープリセットに限定。
- NativePresetCatalog、BitwigNestedDevices、BitwigArrangementReader、ArrangementController、UtilityDeviceTool、McpServerManager、NativePresetCatalogTest、PolymerTest、PolymerToolTest、bitwig-mcp.py、READMEを変更。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 282件、tools/ python3 -B -m unittest discover 22件、git diff --check成功。退避・配置後doctorでmissing空、配置・機能一致。
- Polymer Tutorial Lab の追加track 9で異種UUID拒否、additive pad.bwpreset・Chorus Widener 1のキー・Amphitheatreを照合。Polymer 233候補と挿入後117項目確認。コピーは未保存。ユーザー領域のネイティブ同名候補は合成テストで検証。再検証はREADMEの空レイヤー例。残作業なし。

## Polymer Companion試聴（完了）
- Polymerを検索し、Companionで複数の音色を試聴できるようにする。実機のWAV・マニフェストと既存経路の回帰を確認。
- 試聴用インデックス未作成。新規タブ Polymer Preview C4 を /private/tmp/PolymerPreview-31extfa3 に作成。空Audioトラックを除き、140 BPM、MIDI60/80、4拍、-12dBを保存。既存のpreset_previewとpreset_audition_batchを共用する。
- NativePresetCatalog、PresetIndex、検索・音声・ロード各経路にPolymerの安定キーと実パス変換を追加。ビルド・配置・refreshで233件。Additive Pad/Bite Back Bass/Celestial の3件成功。全件レンダー開始。
- 5件連結WAVとmanifestの生成を確認。初回全テスト285件中PresetSimilarityTestで相対ルート「.」の照合失敗。パス検証をキー自体に集約し再実行。
- 最終整理で実ファイルの解決・相対パス検証をEntry.fileに統一。NativePresetCatalog、PresetIndex、PresetPreviews、PresetRecommender、PresetSearch、PresetVoicing、McpServerManager、PresetLibraryTool、preset-language.json、PolymerPreviewTest、READMEを変更。JDK21 ./gradlew --offline --settings-file local.settings.gradle.kts test bwextension 285件、tools/ python3 -B -m unittest discover 22件成功。配置後doctor一致、git diff --check成功。
- 追加230件を含む233件全てのWAVとハッシュ一致。refresh後も233件、has_preview=false 0件、preset_load dry_run、試聴トラック空を確認。Polymer Tutorial Lab に復帰し ./audition preset Polymer で10件・55.929秒、全区間に音声、実パネルMCP同期済みと2/10への切替を確認。評価・音源挿入なし。再生成はREADME参照。残作業なし。
