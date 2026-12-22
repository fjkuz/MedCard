# MedCard

Android-приложение для учёта лекарств, приёмов и визитов к врачу.

## Запуск на этом компьютере

Откройте проект в Android Studio и запустите модуль app. Для установки готового APK на эмулятор MedCard можно запустить [Запуск MedCard.cmd](<Запуск MedCard.cmd>). Если приложение уже установлено, скрипт откроет установленную версию.

Обычная сборка использует сервер Render и облачную базу Neon. Для неё достаточно интернета. [Код сервера](https://github.com/fjkuz/MedCard-server) хранится отдельно.

## Проверка с локальным сервером

Скрипт [Run-Tests.ps1](tests/Run-Tests.ps1) использует такую структуру папок на этом компьютере.

    Projects/
      AndroidStudioProjects/MedCard/
      MedCard-server/
        .local/pg/bin/

Запустите из корня проекта приложения в PowerShell 7.

~~~powershell
pwsh -File .\tests\Run-Tests.ps1 -NoAndroid
~~~

Для проверки интерфейса запустите эмулятор и замените -NoAndroid на -Device emulator-5554, указав его фактический идентификатор из adb devices. Тест использует отдельное приложение ru.practice.medcard.qa и локальный сервер на порту 18765. Скрипт создаёт отдельную базу PostgreSQL на порту 55457 и завершает оба процесса после проверки. Результаты остаются в %LOCALAPPDATA%\MedCardDev\run07-*.

На другом компьютере укажите пути к JDK 21, Android SDK и каталогу bin PostgreSQL 17 параметрами -Jdk, -Sdk и -PgBin. Локальная копия PostgreSQL в Git не входит.

## Материалы практики

- [Документы](docs)
- [Тест-кейсы](tests/07_Тест-кейсы.xlsx)
- [Архивный отчёт Gradle](tests/protocols/Gradle/index.html)
- [Отчёт JaCoCo](tests/protocols/JaCoCo/index.html)

Приложение и сервер принимают пароли длиной от 8 до 50 символов включительно.
