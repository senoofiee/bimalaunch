package com.ren42377.bimalaunch.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ren42377.bimalaunch.R
import com.ren42377.bimalaunch.data.model.AppLanguage
import com.ren42377.bimalaunch.ui.theme.BimaMotion
import com.ren42377.bimalaunch.ui.theme.BimaTheme

/**
 * Top bar showing the BimaLaunch book icon and brand title, plus optional
 * language (ID / EN) and light/dark theme controls on the main screens.
 */
@Composable
fun BrandHeader(
    brandName: String,
    modifier: Modifier = Modifier,
    showControls: Boolean = false,
    language: AppLanguage = AppLanguage.ID,
    isDarkTheme: Boolean = false,
    onToggleLanguage: (() -> Unit)? = null,
    onToggleTheme: (() -> Unit)? = null
) {
    val colors = BimaTheme.colors
    val controlBg by animateColorAsState(
        targetValue = colors.surfaceCard,
        animationSpec = BimaMotion.fastTween(),
        label = "themeCircleBg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(id = R.drawable.ic_akar_book_open),
                contentDescription = brandName,
                tint = colors.textPrimary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = brandName,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
        }

        if (showControls) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onToggleLanguage?.invoke() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ID",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (language == AppLanguage.ID) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (language == AppLanguage.ID) colors.textPrimary else colors.textSecondary
                    )
                    Text(
                        text = " / ",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary
                    )
                    Text(
                        text = "EN",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (language == AppLanguage.EN) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (language == AppLanguage.EN) colors.textPrimary else colors.textSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(controlBg)
                        .clickable { onToggleTheme?.invoke() },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isDarkTheme,
                        transitionSpec = {
                            (fadeIn(tween(220, easing = BimaMotion.EaseOutSnappy)) +
                                scaleIn(
                                    initialScale = 0.65f,
                                    animationSpec = tween(260, easing = BimaMotion.EaseOutSnappy)
                                )) togetherWith
                                (fadeOut(tween(140, easing = BimaMotion.EaseOutSnappy)) +
                                    scaleOut(
                                        targetScale = 0.65f,
                                        animationSpec = tween(140, easing = BimaMotion.EaseOutSnappy)
                                    ))
                        },
                        label = "themeIconTransition"
                    ) { dark ->
                        Icon(
                            painter = painterResource(
                                id = if (dark) R.drawable.ic_akar_moon else R.drawable.ic_akar_sun
                            ),
                            contentDescription = if (dark) "Dark Mode" else "Light Mode",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
