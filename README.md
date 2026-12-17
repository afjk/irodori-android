# いろどり読み上げ

日本語の文章を Android 端末上で音声にして再生する、[irodori-cpu](https://github.com/nyosegawa/irodori-cpu) を使った非公式アプリです。モデルを取り込んだあとはオフラインで使えます。

入力した文章を標準または声 A・B・C で読み上げます。

## 追加機能

- **画面構成**: メイン画面は文章入力・声質選択・話し方の指示・
  数値スライダー・読み上げに絞り、声ファイルの登録、モデル、
  言語（language）から計算精度（precision）までは設定ページに分けました。
- **声ファイルの登録**: 設定ページで任意の `.voice.gguf` を複数まとめて
  登録でき、登録済みの声は一覧で「使う」「削除」を操作できます。
  メイン画面の声質は登録した声から選びます。
- **声クローン作成**: 設定ページで原稿を読み上げて録音（48kHzモノラル、
  最大115秒）し、名前を付けて声ファイルを作成・登録できます。
- **数値スライダー**: シード（seed）、ステップ数（steps）、速さ（speed）、
  長さの倍率（duration_scale）はスライダーで調整し、
  「既定値を使う」「毎回ランダム」の切り替えも付けました。
- **エンジンオプション**: スレッド数（threads）と計算精度
  （precision: int8 / bf16 / f32）を変更できます。声ファイルの登録・削除と
  あわせて、次回読み上げ時にエンジンを再起動して反映します。
- 設定は端末に保存され、次回起動時も保持されます。合成後に端末のメディア音量で再生し、**生成時間**と**音声の長さ**を表示します。生成時間には、起動時のモデル読み込みは含まれません。設定で生成時間の詳細表示を有効にすると、段階別の内訳も表示します。デコーダーは標準・蒸留 w768・蒸留 w384 から選べます。画面を開いている間は同じ合成プロセスでモデルを再利用します。

## インストール

1. [GitHub Releases](https://github.com/afjk/irodori-android/releases) から ARM64 用 APK を入手してインストールします。
2. [Irodori-TTS v5-Small-MF Q8_0 モデル（GGUF、約1.65 GB）](https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-MF-GGUF/resolve/6b7f6db8ff613a2c176af66abca74abef3164246/Irodori-TTS-1.3B-MF-v5-Q8_0.gguf) を端末の「ダウンロード」などに保存します。
3. アプリの設定ページで「モデルファイルを選択」から GGUF を取り込むか、モデル（MF／PDD-4step／PDD-2step／v5-Small）を選んでURLから直接ダウンロードし、「読み上げできます」と表示されるまで待ちます。
4. 文章を入力し、声質を選んで「読み上げる」を押します。

プレビュー版は **Android 9 以上の ARM64 端末**を対象としています。実機検証環境は **Sony Xperia SOG02（Android 12）** です。モデルは APK と別配布です。モデルは1つあたり約1.65〜1.76 GBで、複数モデルを保持する場合はその合計が必要です。ファイル選択で取り込む場合は、ダウンロードした GGUF とアプリ内のコピーを両方置くあいだ、対象モデルの約2倍の空き容量が必要です。取り込み時にモデルのサイズと SHA-256 を検証します。

動作報告には端末名、Android バージョン、アプリのバージョンを添えてください。 [Issues](https://github.com/afjk/irodori-android/issues)

## ソースからビルド

JDK 11 以上、CMake 3.20 以上、Git、zip、Android SDK Platform 35、Build Tools 35.0.0、Android NDK r29（29.0.14206865）を用意します。

```sh
git clone https://github.com/afjk/irodori-android.git
cd irodori-android
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
./build.sh
```

`dist/irodori-android-debug-arm64.apk` が生成されます。初回ビルドで上流のコミットを取得し、NDK でエンジンを組み込みます（Android向けパッチは不要になりました）。ビルドに GGUF モデルは不要です。配布用 APK を署名する場合は、配布鍵の `IRODORI_KEYSTORE`、保護したパスワードファイルの `IRODORI_KEYSTORE_PASSWORD_FILE`、必要に応じて `IRODORI_KEY_ALIAS` を設定し、`./build.sh release` を実行します。

## クレジットとライセンス

- アプリは [Apache License 2.0](LICENSE) です。エンジンは [nyosegawa/irodori-cpu のコミット `76a4b65`](https://github.com/nyosegawa/irodori-cpu/commit/76a4b6505d38878f9ba7428b16a991ce5d1f4204)（「Release 0.2.0」コミット。まだタグ／リリースにはなっていません）をベースにしています。ARM64 NEON／SDOT などの Android 向け対応はエンジン本体に入っており、アプリ側のパッチはありません。
- モデルは MF／PDD-4step／PDD-2step／v5-Small から選べます（いずれも Q8_0 GGUF、サイズと SHA-256 を検証）。PDD はステップ数固定のため、ステップ指定は送りません。ライセンスと利用上の条件は [モデルカード](https://huggingface.co/Aratako/Irodori-TTS-v5-Small-MF#license--ethical-restrictions) を参照してください。GGUF は [speech.cpp の配布用変換](https://github.com/nyosegawa/speech.cpp/blob/main/docs/models/irodori-tts.md) です。
- 声 A・B・C はモデルが生成した別々の音声を参照にしたプリセットです。録音した実在の人物の音声は使っていません。
