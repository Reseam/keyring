export GRADLE_OPTS := "-Xmx1g"

gradle := "./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx1536m"
engine := "1.6.0"
reseam := "build/engine/reseam"

check:
    {{ gradle }} :app:lintRelease :app:assembleDebug

release tag:
    curl -fsSL --create-dirs -o {{ reseam }} https://cdn.reseam.app/engine/v{{ engine }}/reseam-linux-x64
    chmod +x {{ reseam }}
    echo "$ANDROID_KEYSTORE_B64" | base64 -d > build/keystore.jks
    RESEAM_KEYSTORE="$PWD/build/keystore.jks" {{ gradle }} :app:stageRelease -PkeyringVersion={{ tag }}
    # Patch releases download the version they pin, so none is ever deleted.
    {{ reseam }} release files app/build/release --tag {{ tag }} --to s3://reseam-releases/keyring --forge-release
    # The GitHub mirror gets the same file, as a second place to download it from.
    git push "https://x-access-token:$MIRROR_RELEASE_TOKEN@github.com/Reseam/keyring.git" refs/tags/{{ tag }}
    GITHUB_SERVER_URL=https://github.com GITHUB_API_URL=https://api.github.com RELEASE_TOKEN="$MIRROR_RELEASE_TOKEN" \
        {{ reseam }} release files app/build/release --tag {{ tag }}
