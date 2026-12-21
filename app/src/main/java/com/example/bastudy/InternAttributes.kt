package com.example.bastudy

data class InternAttributes(
    // last 4 digits are missing
    val tempUUID: String = "18ea2510-879d-45b0-834c-2bbef42c",

    // links to your own surveys (must contain a "?")
    val surveylink: String = "https://example.com/your-survey?lang=en",
    val finalSurveylink: String = "https://example.com/your-final-survey?lang=en"
)
