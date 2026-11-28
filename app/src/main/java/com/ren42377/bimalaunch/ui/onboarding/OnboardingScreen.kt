package com.ren42377.bimalaunch.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.ui.components.BrandHeader
import com.ren42377.bimalaunch.ui.components.DecorativeBackground
import com.ren42377.bimalaunch.ui.strings.AppStrings
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme

enum class OnboardingStep(val index: Int) {
    NOTIFICATIONS(0),
    INSTALL_PACKAGES(1)
}

/**
 * Multi-step initial setup flow requesting notification permission first,
 * then unknown-app installation permission, accompanied by a segmented step bar.
 */
@Composable
fun OnboardingScreen(
    step: OnboardingStep,
    strings: AppStrings,
    onAllowNotificationsClick: () -> Unit,
    onAllowInstallClick: () -> Unit,
    onSkipStepClick: () -> Unit,
    onBackToPreviousStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val targetProgress = (step.index + 1) / OnboardingStep.entries.size.toFloat()

    BackHandler(enabled = step == OnboardingStep.INSTALL_PACKAGES) {
        onBackToPreviousStep()
    }

    DecorativeBackground(modifier = modifier) {
        Column(
            modifier = Modifier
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
                    fadeIn(animationSpec = BimaMotion.baseTween()) togetherWith
                        fadeOut(animationSpec = BimaMotion.fastTween())
                },
                label = "onboardingStepTransition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { currentStep ->
                val iconRes = when (currentStep) {
                    OnboardingStep.NOTIFICATIONS -> R.drawable.ic_akar_bell
                    OnboardingStep.INSTALL_PACKAGES -> R.drawable.ic_akar_download
                }
                val title = when (currentStep) {
                    OnboardingStep.NOTIFICATIONS -> strings.onboardingTitle
                    OnboardingStep.INSTALL_PACKAGES -> strings.onboardingInstallTitle
                }
                val description = when (currentStep) {
                    OnboardingStep.NOTIFICATIONS -> strings.onboardingDescription
                    OnboardingStep.INSTALL_PACKAGES -> strings.onboardingInstallDescription
                }
                val primaryButtonLabel = when (currentStep) {
                    OnboardingStep.NOTIFICATIONS -> strings.onboardingAllowButton
                    OnboardingStep.INSTALL_PACKAGES -> strings.onboardingInstallAllowButton
                }
                val onPrimaryClick = when (currentStep) {
                    OnboardingStep.NOTIFICATIONS -> onAllowNotificationsClick
                    OnboardingStep.INSTALL_PACKAGES -> onAllowInstallClick
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceCard),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = iconRes),
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    Text(
                        text = strings.onboardingEyebrow,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = title,
                        style = MaterialTheme.typography.displayLarge,
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(40.dp))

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
                        onClick = onSkipStepClick,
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
                            text = strings.onboardingLaterButton,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

/**
 * Segmented linear step indicator matching the reference style: rounded active bar,
 * gap, muted remaining track, and an end-stop dot.
 */
@Composable
private fun OnboardingProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val colors = BimaTheme.colors
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.05f, 1f),
        animationSpec = BimaMotion.baseTween(),
        label = "onboardingProgress"
    )

    Canvas(
        modifier = modifier.height(6.dp)
    ) {
        val trackHeight = size.height
        val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
        val gapPx = 6.dp.toPx()
        val activeWidth = (size.width * animatedProgress).coerceIn(trackHeight, size.width)

        drawRoundRect(
            color = colors.primary,
            topLeft = Offset.Zero,
            size = Size(activeWidth, trackHeight),
            cornerRadius = cornerRadius
        )

        val remainingStart = activeWidth + gapPx
        if (remainingStart + trackHeight < size.width) {
            val remainingWidth = size.width - remainingStart
            drawRoundRect(
                color = colors.surfaceDisabled,
                topLeft = Offset(remainingStart, 0f),
                size = Size(remainingWidth, trackHeight),
                cornerRadius = cornerRadius
            )
            drawCircle(
                color = colors.primary,
                radius = trackHeight / 2f,
                center = Offset(size.width - trackHeight / 2f, trackHeight / 2f)
            )
        }
    }
}
