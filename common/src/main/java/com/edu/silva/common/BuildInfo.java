package com.edu.silva.common;

/**
 * Informações de build expostas por variáveis de ambiente preenchidas na
 * construção da imagem (Docker/CI). Quando ausentes, mantém o comportamento
 * local sem inventar um commit.
 */
public final class BuildInfo {

    public static final String VERSION_ENV = "APP_VERSION";
    public static final String COMMIT_ENV = "GIT_COMMIT";
    private static final int SHORT_COMMIT_LENGTH = 12;

    private BuildInfo() {
    }

    public static String version(String fallback) {
        String value = readEnv(VERSION_ENV);
        return value == null ? fallback : value;
    }

    public static String commit() {
        return readEnv(COMMIT_ENV);
    }

    public static String versionLabel(String fallback) {
        String version = version(fallback);
        String commit = commit();
        if (commit == null) {
            return version;
        }
        String shortCommit = commit.length() > SHORT_COMMIT_LENGTH
                ? commit.substring(0, SHORT_COMMIT_LENGTH) : commit;
        return version + " (" + shortCommit + ")";
    }

    public static String describe(String description) {
        String version = readEnv(VERSION_ENV);
        String commit = readEnv(COMMIT_ENV);
        if (version == null && commit == null) {
            return description;
        }
        String build = "Build: versão " + (version == null ? "n/d" : version)
                + " · commit " + (commit == null ? "n/d" : commit);
        return description == null || description.isBlank() ? build : description + "\n\n" + build;
    }

    private static String readEnv(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value.trim();
    }
}
