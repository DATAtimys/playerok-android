Playerok — Android-приложение (Kotlin + WebView)

Открывает: https://playerok.com/profile/TmSHOP1/products
Package:   com.playerok.app

КАК ЗАПУСТИТЬ
1. Android Studio -> File -> Open -> выберите эту папку.
2. Дождитесь Gradle Sync (нужен интернет). Если Studio предложит установить
   SDK Platform 35 — согласитесь.
3. Подключите телефон или запустите эмулятор и нажмите Run.

КАК СОБРАТЬ APK
Build -> Build APK(s)
Готовый файл: app/build/outputs/apk/debug/app-debug.apk

APK БЕЗ ANDROID STUDIO
Загрузите содержимое этой папки в свой репозиторий на GitHub
(файл .github/workflows/build-apk.yml уже внутри). Вкладка Actions
соберёт APK сама, готовый файл появится в разделе Releases.

ГДЕ ЧТО МЕНЯТЬ
- Ссылка сайта:   app/src/main/java/com/playerok/app/MainActivity.kt (START_URL)
- Название:       app/src/main/res/values/strings.xml
- Цвет:           app/src/main/res/values/colors.xml
- Иконки (PNG):   app/src/main/res/mipmap-*/
  (или правый клик на res -> New -> Image Asset)
