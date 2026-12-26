package com.edu.silva.study.domain.enums

enum class StudyCreditFeature(val key: String) {
    ABNT_REVIEW("abntReview"),
    SIMULATION("simulation");

    companion object {
        fun fromKey(key: String): StudyCreditFeature? =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
    }
}
