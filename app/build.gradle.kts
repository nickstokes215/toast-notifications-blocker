// Сборка пакета Android.
// Зачем: получить APK модуля для LSPosed.
// Когда: по явной просьбе собрать основную платформу, не «заодно» с чем-то ещё.
// Нельзя сломать: versionName совпадает с верхней записью CHANGELOG.md и пишется людям как есть
// (сейчас допустима строка с хвостом нулей). versionCode — служебный счётчик, он не равен номеру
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
        versionCode = 9
        // Человеческий номер. Совпадает с журналом. Упаковщик эту строку принимает.
        versionName = "1.00"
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
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui:1.7.6")
    implementation("androidx.compose.ui:ui-tooling-preview:1.7.6")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    compileOnly(files("libs/xposed-api-82.jar"))
    debugImplementation("androidx.compose.ui:ui-tooling:1.7.6")
}
