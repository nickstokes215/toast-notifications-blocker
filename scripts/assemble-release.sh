#!/bin/sh
# Сборка основной платформы (Android).
# Зачем: получить релизный APK из дерева, без чужого ключа в репозитории.
# Когда: только по явной просьбе собрать Android. Другие системы этой меткой не стартуют.
# Нельзя сломать: versionName равен верхней записи CHANGELOG.md; versionCode только растёт;
# на витрину файл кладётся как toast-notifications-blocker_<номер>.apk, не как app-release.apk.
# Служебная строка упаковщика не показывается людям. Нет TNB_KEYSTORE — подпись не выдумывается.

set -eu
cd "$(dirname "$0")/.."
./gradlew assembleRelease --no-daemon
echo "Пакет: app/build/outputs/apk/release/app-release.apk"
echo "Имя на витрине берётся из CHANGELOG.md, не из этого пути."
