package eu.kanade.tachiyomi.ui.onboarding

enum class OnboardingStepId {
    WELCOME,
    APPEARANCE,
    PERMISSIONS,
    READY,
}

data class OnboardingState(
    val currentIndex: Int = 0,
    val totalSteps: Int = OnboardingStepId.entries.size,
) {
    val currentStep: OnboardingStepId
        get() = OnboardingStepId.entries[currentIndex.coerceIn(0, (OnboardingStepId.entries.size - 1).coerceAtLeast(0))]

    val isFirstStep: Boolean
        get() = currentIndex <= 0

    val isLastStep: Boolean
        get() = currentIndex >= totalSteps - 1

    val progress: Float
        get() = if (totalSteps <= 0) 1f else ((currentIndex + 1).coerceIn(0, totalSteps)).toFloat() / totalSteps.toFloat()

    fun next(): OnboardingState = copy(currentIndex = (currentIndex + 1).coerceAtMost((totalSteps - 1).coerceAtLeast(0)))

    fun back(): OnboardingState = copy(currentIndex = (currentIndex - 1).coerceAtLeast(0))

    fun skipToEnd(): OnboardingState = copy(currentIndex = (totalSteps - 1).coerceAtLeast(0))
}

object OnboardingPolicy {
    fun shouldShowOnLaunch(
        shownOnboardingFlow: Boolean,
        lastVersionCode: Int,
        hasLibraryManga: Boolean,
    ): Boolean = !shownOnboardingFlow && lastVersionCode == 0 && !hasLibraryManga

    fun shouldMarkCompletedOnUpgrade(
        shownOnboardingFlow: Boolean,
        lastVersionCode: Int,
        hasLibraryManga: Boolean,
    ): Boolean = !shownOnboardingFlow && (lastVersionCode > 0 || hasLibraryManga)
}
