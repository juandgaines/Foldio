package com.plcoding.foldio.auth.presentation.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import com.plcoding.foldio.core.designsystem.theme.FoldioPrimary
import com.plcoding.foldio.core.designsystem.theme.FoldioSpacing
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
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
    // U5 (#228): phone-landscape gets a two-pane layout so the illustration and
    // the heading/body/CTA don't squash into a 390dp-tall column.
    val isLandscape =
        currentDeviceConfiguration() == DeviceConfiguration.MOBILE_LANDSCAPE

    FoldioScaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = spacing.lg, vertical = spacing.md),
        ) {
            OnboardingSkip(
                isLastPage = state.isLastPage,
                onSkip = { onAction(OnboardingAction.OnSkipClick) },
            )

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnboardingIllustrationPager(
                        pagerState = pagerState,
                        pages = pages,
                        illustrationSize = 200.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    OnboardingTextAndCta(
                        state = state,
                        page = pages[state.currentPage],
                        onAction = onAction,
                        spacing = spacing,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    )
                }
            } else {
                // ONB-LAYOUT-1: illustration occupies the top ~60%; the
                // dots/heading/body/CTA stay anchored in the bottom ~40%.
                OnboardingIllustrationPager(
                    pagerState = pagerState,
                    pages = pages,
                    illustrationSize = 260.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                OnboardingTextAndCta(
                    state = state,
                    page = pages[state.currentPage],
                    onAction = onAction,
                    spacing = spacing,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// Skip button (top-right). Hidden on the last page because the primary CTA on
// that page already completes onboarding.
@Composable
private fun OnboardingSkip(isLastPage: Boolean, onSkip: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        if (!isLastPage) {
            TextButton(onClick = onSkip) {
                Text(
                    text = stringResource(Res.string.onboarding_skip),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Spacer(modifier = Modifier.height(48.dp))
        }
    }
}

@Composable
private fun OnboardingIllustrationPager(
    pagerState: androidx.compose.foundation.pager.PagerState,
    pages: List<OnboardingPageContent>,
    illustrationSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(state = pagerState, modifier = modifier) { pageIndex ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            pages[pageIndex].illustration(Modifier.size(illustrationSize))
        }
    }
}

@Composable
private fun OnboardingTextAndCta(
    state: OnboardingState,
    page: OnboardingPageContent,
    onAction: (OnboardingAction) -> Unit,
    spacing: FoldioSpacing,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PageIndicator(
            currentPage = state.currentPage,
            totalPages = state.totalPages,
        )

        VerticalSpacer(height = spacing.lg)

        Text(
            text = stringResource(page.title),
            // ONB-HEADING-1: 28sp ExtraBold via displaySmall (not headlineMedium).
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        VerticalSpacer(height = 12.dp)

        Text(
            text = stringResource(page.description),
            // ONB-BODY-1/2: Inter Regular 15sp (bodyLarge) muted gray.
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Normal,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        else MaterialTheme.colorScheme.outline
                    ),
            )
        }
    }
}
