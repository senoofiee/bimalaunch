package com.ren42377.bimalaunch.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ui.components.BrandHeader
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class OnboardingStep(val index: Int) {
    NOTIFICATIONS(0),
    INSTALL_PACKAGES(1),
    AI_PROVIDERS(2)
}

/**
 * Multi-step initial setup flow requesting notification permission first,
 * unknown-app installation permission second, and optional AI provider setup third,
 * with animated icons and staggered text transitions.
 */
@Composable
fun OnboardingScreen(
    step: OnboardingStep,
    strings: AppStrings,
    connectedExtraProviderCount: Int,
    onAllowNotificationsClick: () -> Unit,
    onAllowInstallClick: () -> Unit,
    onConfigureAiProvidersClick: () -> Unit,
    onCompleteOnboardingClick: () -> Unit,
    onSkipStepClick: () -> Unit,
    onBackToPreviousStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val targetProgress = (step.index + 1) / OnboardingStep.entries.size.toFloat()

    BackHandler(enabled = step != OnboardingStep.NOTIFICATIONS) {
        onBackToPreviousStep()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        BrandHeader(
            brandName = strings.brandName,
            showControls = false
        )

        OnboardingProgressBar(
            progress = targetProgress,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        )

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                fadeIn(animationSpec = tween(220, easing = BimaMotion.EaseOutSnappy)) togetherWith
                    fadeOut(animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy))
            },
            label = "onboardingStepTransition",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { currentStep ->
            val title = when (currentStep) {
                OnboardingStep.NOTIFICATIONS -> strings.onboardingTitle
                OnboardingStep.INSTALL_PACKAGES -> strings.onboardingInstallTitle
                OnboardingStep.AI_PROVIDERS -> strings.onboardingAiTitle
            }
            val description = when (currentStep) {
                OnboardingStep.NOTIFICATIONS -> strings.onboardingDescription
                OnboardingStep.INSTALL_PACKAGES -> strings.onboardingInstallDescription
                OnboardingStep.AI_PROVIDERS -> strings.onboardingAiDescription
            }
            val helperNote = if (currentStep == OnboardingStep.AI_PROVIDERS) {
                strings.onboardingAiDefaultNote
            } else {
                null
            }
            val connectedLabel = if (
                currentStep == OnboardingStep.AI_PROVIDERS && connectedExtraProviderCount > 0
            ) {
                String.format(strings.onboardingAiConnectedCount, connectedExtraProviderCount)
            } else {
                null
            }
            val primaryButtonLabel = when (currentStep) {
                OnboardingStep.NOTIFICATIONS -> strings.onboardingAllowButton
                OnboardingStep.INSTALL_PACKAGES -> strings.onboardingInstallAllowButton
                OnboardingStep.AI_PROVIDERS -> if (connectedExtraProviderCount > 0) {
                    strings.onboardingAiContinueButton
                } else {
                    strings.onboardingAiAddButton
                }
            }
            val secondaryButtonLabel = when (currentStep) {
                OnboardingStep.AI_PROVIDERS -> if (connectedExtraProviderCount > 0) {
                    strings.onboardingAiAddAnotherButton
                } else {
                    strings.onboardingLaterButton
                }
                else -> strings.onboardingLaterButton
            }
            val onPrimaryClick = when (currentStep) {
                OnboardingStep.NOTIFICATIONS -> onAllowNotificationsClick
                OnboardingStep.INSTALL_PACKAGES -> onAllowInstallClick
                OnboardingStep.AI_PROVIDERS -> if (connectedExtraProviderCount > 0) {
                    onCompleteOnboardingClick
                } else {
                    onConfigureAiProvidersClick
                }
            }
            val onSecondaryClick = when (currentStep) {
                OnboardingStep.AI_PROVIDERS -> if (connectedExtraProviderCount > 0) {
                    onConfigureAiProvidersClick
                } else {
                    onSkipStepClick
                }
                else -> onSkipStepClick
            }

            OnboardingStepBody(
                step = currentStep,
                eyebrow = strings.onboardingEyebrow,
                title = title,
                description = description,
                helperNote = helperNote,
                connectedStatusLabel = connectedLabel,
                primaryButtonLabel = primaryButtonLabel,
                secondaryButtonLabel = secondaryButtonLabel,
                onPrimaryClick = onPrimaryClick,
                onSecondaryClick = onSecondaryClick
            )
        }
    }
}

@Composable
private fun OnboardingStepBody(
    step: OnboardingStep,
    eyebrow: String,
    title: String,
    description: String,
    helperNote: String?,
    connectedStatusLabel: String?,
    primaryButtonLabel: String,
    secondaryButtonLabel: String,
    onPrimaryClick: () -> Unit,
    onSecondaryClick: () -> Unit
) {
    val colors = BimaTheme.colors
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 22.dp.toPx() }

    val badgeAlpha = remember(step) { Animatable(0f) }
    val badgeScale = remember(step) { Animatable(0.86f) }
    val eyebrowAnim = remember(step) { Animatable(0f) }
    val titleAnim = remember(step) { Animatable(0f) }
    val descAnim = remember(step) { Animatable(0f) }
    val actionsAnim = remember(step) { Animatable(0f) }

    LaunchedEffect(step) {
        val spec = tween<Float>(durationMillis = 420, easing = BimaMotion.EaseOutSnappy)
        launch { badgeAlpha.animateTo(1f, tween(300, easing = BimaMotion.EaseOutSnappy)) }
        launch { badgeScale.animateTo(1f, tween(380, easing = BimaMotion.EaseOutSnappy)) }
        launch {
            delay(50)
            eyebrowAnim.animateTo(1f, spec)
        }
        launch {
            delay(110)
            titleAnim.animateTo(1f, spec)
        }
        launch {
            delay(170)
            descAnim.animateTo(1f, spec)
        }
        launch {
            delay(230)
            actionsAnim.animateTo(1f, spec)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .graphicsLayer {
                    alpha = badgeAlpha.value
                    scaleX = badgeScale.value
                    scaleY = badgeScale.value
                }
                .clip(CircleShape)
                .background(colors.surfaceCard),
            contentAlignment = Alignment.Center
        ) {
            when (step) {
                OnboardingStep.NOTIFICATIONS -> AnimatedBellIcon()
                OnboardingStep.INSTALL_PACKAGES -> AnimatedDownloadIcon()
                OnboardingStep.AI_PROVIDERS -> AnimatedAiIcon()
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Start,
                modifier = Modifier.graphicsLayer {
                    alpha = eyebrowAnim.value
                    translationY = slideOffsetPx * (1f - eyebrowAnim.value)
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.displayLarge,
                color = colors.textPrimary,
                textAlign = TextAlign.Start,
                modifier = Modifier.graphicsLayer {
                    alpha = titleAnim.value
                    translationY = slideOffsetPx * (1f - titleAnim.value)
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                textAlign = TextAlign.Start,
                modifier = Modifier.graphicsLayer {
                    alpha = descAnim.value
                    translationY = slideOffsetPx * (1f - descAnim.value)
                }
            )

            if (!helperNote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = helperNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textDisabled,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.graphicsLayer {
                        alpha = descAnim.value
                        translationY = slideOffsetPx * (1f - descAnim.value)
                    }
                )
            }

            if (!connectedStatusLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = descAnim.value
                            translationY = slideOffsetPx * (1f - descAnim.value)
                        }
                        .clip(RoundedCornerShape(50))
                        .background(colors.surfaceCard)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_akar_circle_check),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = connectedStatusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(36.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = actionsAnim.value
                    translationY = slideOffsetPx * (1f - actionsAnim.value)
                }
        ) {
            Button(
                onClick = onPrimaryClick,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = primaryButtonLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onSecondaryClick,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, colors.borderPrimary),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colors.textPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = secondaryButtonLabel,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

/**
 * Animates the bell icon from its top pivot like a ringing chime followed by a calm pause.
 */
@Composable
private fun AnimatedBellIcon() {
    val colors = BimaTheme.colors
    val infiniteTransition = rememberInfiniteTransition(label = "bellChime")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2200
                0f at 0
                16f at 140
                -15f at 280
                12f at 420
                -9f at 560
                5f at 700
                0f at 860
                0f at 2200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "bellRotation"
    )

    Icon(
        painter = painterResource(id = R.drawable.ic_akar_bell),
        contentDescription = null,
        tint = colors.textPrimary,
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 0.15f)
                rotationZ = rotation
            }
    )
}

/**
 * Gently scales the download icon larger and smaller in a smooth breathing pulse.
 */
@Composable
private fun AnimatedDownloadIcon() {
    val colors = BimaTheme.colors
    val infiniteTransition = rememberInfiniteTransition(label = "downloadPulse")

    val scale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "downloadScale"
    )

    Icon(
        painter = painterResource(id = R.drawable.ic_akar_download),
        contentDescription = null,
        tint = colors.textPrimary,
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    )
}

/**
 * Gently pulses and rocks the AI spark icon for the provider setup onboarding step.
 */
@Composable
private fun AnimatedAiIcon() {
    val colors = BimaTheme.colors
    val infiniteTransition = rememberInfiniteTransition(label = "aiOnboardingPulse")

    val scale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aiScale"
    )
    val rotation by infiniteTransition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aiRotation"
    )

    Icon(
        painter = painterResource(id = R.drawable.ic_settings_auto_awesome),
        contentDescription = null,
        tint = colors.primary,
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
            }
    )
}

/**
 * Segmented linear step indicator matching the reference style: rounded active bar,
 * gap, muted remaining track, and an end-stop dot that smoothly merges as progress completes.
 */
@Composable
private fun OnboardingProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val target = progress.coerceIn(0.05f, 1f)
    val animatedProgress = remember { Animatable(0.06f) }

    LaunchedEffect(target) {
        if (target > 0.4f) {
            // Brief settle delay so the bar expansion remains clearly visible after dialog dismissal.
            delay(100)
        }
        animatedProgress.animateTo(
            targetValue = target,
            animationSpec = tween(
                durationMillis = 580,
                easing = BimaMotion.EaseOutSnappy
            )
        )
    }

    Canvas(
        modifier = modifier.height(6.dp)
    ) {
        val trackHeight = size.height
        val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
        val gapPx = 6.dp.toPx()
        val activeWidth = (size.width * animatedProgress.value).coerceIn(trackHeight, size.width)

        val remainingStart = activeWidth + gapPx
        val remainingWidth = (size.width - remainingStart).coerceAtLeast(0f)

        if (remainingWidth > trackHeight) {
            drawRoundRect(
                color = colors.surfaceDisabled,
                topLeft = Offset(remainingStart, 0f),
                size = Size(remainingWidth, trackHeight),
                cornerRadius = cornerRadius
            )
        }

        if (activeWidth < size.width) {
            drawCircle(
                color = colors.primary,
                radius = trackHeight / 2f,
                center = Offset(size.width - trackHeight / 2f, trackHeight / 2f)
            )
        }

        drawRoundRect(
            color = colors.primary,
            topLeft = Offset.Zero,
            size = Size(activeWidth, trackHeight),
            cornerRadius = cornerRadius
        )
    }
}
