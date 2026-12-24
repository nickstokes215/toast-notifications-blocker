// Сборка пакета Android.
// Зачем: получить APK модуля для LSPosed.
// Когда: по явной просьбе собрать основную платформу, не «заодно» с чем-то ещё.
// Нельзя сломать: versionName совпадает с верхней записью CHANGELOG.md и пишется людям как есть
// (сейчас допустима строка с хвостом нулей). versionCode — служебный счётчик, он не равен номером
// для людей, растёт на единицу и назад не откатывается. Имя файла на витрине — не имя из
// app/build, а toast-notifications-blocker_<номер из журнала>.apk. Пароль и файл ключа сюда не писать:
// их задают переменные окружения сборщика. Нет переменных — пакет выходит без подписи, чужой ключ не подставляется.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ru.nickstokes215.toastnotificationsblocker"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.nickstokes215.toastnotificationsblocker"
        minSdk = 31
        targetSdk = 35
        // Служебный счётчик. Не показывать вместо номера из журнала.
        versionCode = 13
        // Человеческий номер. Совпадает с журналом. Упаковщик эту строку принимает.
        versionName = "1.01"
    }

    val keystorePath = System.getenv("TNB_KEYSTORE")
    val keystorePass = System.getenv("TNB_STORE_PASS")
    val keyAlias = System.getenv("TNB_KEY_ALIAS")
    val keyPass = System.getenv("TNB_KEY_PASS")
    if (!keystorePath.isNullOrBlank() && !keystorePass.isNullOrBlank() && !keyAlias.isNullOrBlank() && !keyPass.isNullOrBlank()) {
        signingConfigs {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePass
                this.keyAlias = keyAlias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Локальный jar API 82: LSPosed подставляет классы в рантайме, сеть для Maven не нужна.
    compileOnly(files("libs/xposed-api-82.jar"))
}
