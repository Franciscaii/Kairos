plugins { id("com.android.application") version "9.5.1" }
android {
    namespace = "cl.seguimientoprecio"
    compileSdk = 37
    defaultConfig {
        applicationId = "cl.seguimientoprecio"
        minSdk = 33
        targetSdk = 35
        versionCode = 18
        versionName = "1.17"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
