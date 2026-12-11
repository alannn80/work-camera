pluginManagement {
    repositories {
        // 本機 Maven 倉庫：這台 VM 的 Java 無法直接連網，
        // 所有依賴已先用 curl 抓到 ~/maven-local
        maven { url = uri("file:///home/hatch/maven-local") }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("file:///home/hatch/maven-local") }
    }
}
rootProject.name = "work-camera"
include(":app")
