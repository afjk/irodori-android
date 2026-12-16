# いろどり読み上げ

日本語の文章を Android 端末上で音声にして再生する、[irodori-cpu](https://github.com/nyosegawa/irodori-cpu) を使った非公式アプリです。モデルを取り込んだあとはオフラインで使えます。

入力した文章を標準または声 A・B・C で読み上げます。合成後に端末のメディア音量で再生し、**生成時間**と**音声の長さ**を表示します。生成時間には、起動時のモデル読み込みは含まれません。画面を開いている間は同じ合成プロセスでモデルを再利用します。

## インストール

1. [GitHub Releases](https://github.com/afjk/irodori-android/releases) から ARM64 用 APK を入手してインストールします。
2. [Irodori-TTS v5-Small-MF Q8_0 モデル（GGUF、約1.65 GB）](https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-MF-GGUF/resolve/6b7f6db8ff613a2c176af66abca74abef3164246/Irodori-TTS-1.3B-MF-v5-Q8_0.gguf) を端末の「ダウンロード」などに保存します。
3. アプリの「モデルファイルを選択」から GGUF を取り込み、「読み上げできます」と表示されるまで待ちます。
4. 文章を入力し、声質を選んで「読み上げる」を押します。

プレビュー版は **Android 9 以上の ARM64 端末**を対象としています。実機検証環境は **Sony Xperia SOG02（Android 12）** です。モデルは APK と別配布です。ダウンロードした GGUF とアプリ内のコピーを両方置く場合は、合計約 3.3 GB の空き容量が必要です。取り込み時にモデルのサイズと SHA-256 を検証します。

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

`dist/irodori-android-debug-arm64.apk` が生成されます。初回ビルドで上流のコミットを取得し、[`native/android.patch`](native/android.patch) を適用して NDK でエンジンを組み込みます。ビルドに GGUF モデルは不要です。配布用 APK を署名する場合は、配布鍵の `IRODORI_KEYSTORE`、保護したパスワードファイルの `IRODORI_KEYSTORE_PASSWORD_FILE`、必要に応じて `IRODORI_KEY_ALIAS` を設定し、`./build.sh release` を実行します。

## クレジットとライセンス

- アプリと Android 向けパッチは [Apache License 2.0](LICENSE) です。エンジンは [nyosegawa/irodori-cpu のコミット `635b93f`](https://github.com/nyosegawa/irodori-cpu/commit/635b93f7f54b7ddad1361ac21e20e09f9d63fd10) をベースにしています。パッチには ARM64 NEON／SDOT、Android 向けのオフラインビルド、カーネル検証とベンチマークが含まれます。
- モデルは **Aratako/Irodori-TTS-v5-Small-MF** です。ライセンスと利用上の条件は [モデルカード](https://huggingface.co/Aratako/Irodori-TTS-v5-Small-MF#license--ethical-restrictions) を参照してください。GGUF は [speech.cpp の配布用変換](https://github.com/nyosegawa/speech.cpp/blob/main/docs/models/irodori-tts.md) です。
- 声 A・B・C はモデルが生成した別々の音声を参照にしたプリセットです。録音した実在の人物の音声は使っていません。
