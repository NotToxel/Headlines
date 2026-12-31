package uk.headlines.app

internal enum class Coverage(val label: Int) {
    Both(R.string.coverage_both), Transcript(R.string.transcript), Chapters(R.string.chapters),
    Neither(R.string.coverage_none)
}

internal fun coverage(transcript: String, chapters: String) = when {
    transcript.isNotBlank() && chapters.isNotBlank() -> Coverage.Both
    transcript.isNotBlank() -> Coverage.Transcript
    chapters.isNotBlank() -> Coverage.Chapters
    else -> Coverage.Neither
}
