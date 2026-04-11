package com.plcoding.foldio.auth.presentation.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray
import com.plcoding.foldio.core.designsystem.theme.FoldioPrimary
import com.plcoding.foldio.core.designsystem.theme.FoldioSubtleDark
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.onboarding_features_description
import foldio.composeapp.generated.resources.onboarding_features_title
import foldio.composeapp.generated.resources.onboarding_get_started
import foldio.composeapp.generated.resources.onboarding_next
import foldio.composeapp.generated.resources.onboarding_privacy_description
import foldio.composeapp.generated.resources.onboarding_privacy_title
import foldio.composeapp.generated.resources.onboarding_skip
import foldio.composeapp.generated.resources.onboarding_welcome_description
import foldio.composeapp.generated.resources.onboarding_welcome_title

/**
 * Per-page onboarding content. The illustration is a `@Composable` lambda so each
 * page can render its own hand-coded `Canvas` artwork from
 * [OnboardingIllustrations.kt] (authored by android-dev as the ONB-ILLUS-1 fallback
 * until real Figma vector exports are available).
 */
private data class OnboardingPageContent(
    val title: StringResource,
    val description: StringResource,
    val illustration: @Composable (Modifier) -> Unit,
)

private val onboardingPages: List<OnboardingPageContent>
    @Composable
    get() = listOf(
        OnboardingPageContent(
            title = Res.string.onboarding_welcome_title,
            description = Res.string.onboarding_welcome_description,
            illustration = { modifier -> OnboardingFilesIllustration(modifier = modifier) },
        ),
        OnboardingPageContent(
            title = Res.string.onboarding_features_title,
            description = Res.string.onboarding_features_description,
            illustration = { modifier -> OnboardingCloudIllustration(modifier = modifier) },
        ),
        OnboardingPageContent(
            title = Res.string.onboarding_privacy_title,
            description = Res.string.onboarding_privacy_description,
            illustration = { modifier -> OnboardingLockIllustration(modifier = modifier) },
        ),
    )

@Composable
fun OnboardingScreenRoot(
    viewModel: OnboardingViewModel,
    onOnboardingComplete: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(pageCount = { 3 })

    // Keep ViewModel state in sync with user-driven pager swipes.
    // `snapshotFlow` only emits on distinct changes, so no guard is needed —
    // and adding one would stale-capture `state.currentPage` at launch time.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            viewModel.onAction(OnboardingAction.OnPageChange(page))
        }
    }

    com.plcoding.foldio.core.presentation.util.ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            OnboardingEvent.NavigateToLogin -> onOnboardingComplete()
            is OnboardingEvent.GoToPage -> pagerState.animateScrollToPage(event.page)
        }
    }

    OnboardingScreen(
        state = state,
        pagerState = pagerState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun OnboardingScreen(
    state: OnboardingState,
    pagerState: androidx.compose.foundation.pager.PagerState,
    onAction: (OnboardingAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing
    val pages = onboardingPages

    FoldioScaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = spacing.lg, vertical = spacing.md),
        ) {
            // Skip button (top-right). Hidden on the last page because the
            // primary CTA on that page already completes onboarding.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (!state.isLastPage) {
                    TextButton(onClick = { onAction(OnboardingAction.OnSkipClick) }) {
                        Text(
                            text = stringResource(Res.string.onboarding_skip),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                            ),
                            color = FoldioMutedGray,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(48.dp))
                }
            }

            // ONB-LAYOUT-1: illustration occupies the top ~60% of the screen.
            // The pager only contains the illustration; dots/heading/body/CTA
            // live outside the pager in the bottom ~40% so they stay anchored.
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { pageIndex ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    pages[pageIndex].illustration(Modifier.size(260.dp))
                }
            }

            // Bottom 40%: anchored content.
            PageIndicator(
                currentPage = state.currentPage,
                totalPages = state.totalPages,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            VerticalSpacer(height = spacing.lg)

            val currentPage = pages[state.currentPage]
            Text(
                text = stringResource(currentPage.title),
                // ONB-HEADING-1: 28sp ExtraBold via displaySmall (not headlineMedium).
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = 12.dp)

            Text(
                text = stringResource(currentPage.description),
                // ONB-BODY-1/2: Inter Regular 15sp (bodyLarge) muted gray.
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Normal,
                ),
                color = FoldioMutedGray,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md),
            )

            VerticalSpacer(height = spacing.xl)

            FoldioPrimaryButton(
                text = stringResource(
                    if (state.isLastPage) Res.string.onboarding_get_started
                    else Res.string.onboarding_next
                ),
                onClick = {
                    if (state.isLastPage) onAction(OnboardingAction.OnGetStartedClick)
                    else onAction(OnboardingAction.OnNextClick)
                },
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)
        }
    }
}

@Composable
private fun PageIndicator(
    currentPage: Int,
    totalPages: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(totalPages) { index ->
            val isActive = index == currentPage
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .then(
                        if (isActive) Modifier.width(28.dp)
                        else Modifier.width(8.dp)
                    )
                    .clip(CircleShape)
                    .background(
                        if (isActive) FoldioPrimary
                        else FoldioSubtleDark
                    ),
            )
        }
    }
}
