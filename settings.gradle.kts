pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // FAIL_ON_PROJECT_REPOS 与上面的 pluginManagement 配置是自洽的：
    // 插件解析走 pluginManagement（google / mavenCentral / gradlePluginPortal），
    // 依赖解析统一走下面两个仓库；任何模块若私自写 repositories{} 会直接报错，
    // 避免"某个模块偷偷加了仓库导致依赖来源不可控"。app 模块目前没有 repositories 块。
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ShengYueAudiobook"
include(":app")
