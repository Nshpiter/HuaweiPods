package moe.chenxy.huaweipods.ui.dialogs

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import moe.chenxy.huaweipods.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class RestartScope(
    val packageName: String,
    @StringRes val labelRes: Int,
    val selectedByDefault: Boolean = true,
)

@Composable
fun RestartScopeDialog(
    show: Boolean,
    restarting: Boolean,
    scopes: List<RestartScope>,
    onDismissRequest: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var selectedPackages by remember(show, scopes) {
        mutableStateOf(scopes.filter { it.selectedByDefault }.map { it.packageName }.toSet())
    }

    OverlayDialog(
        modifier = responsiveOverlayDialogModifier(),
        title = stringResource(R.string.restart_scope_title),
        summary = stringResource(
            if (restarting) R.string.restart_scope_running else R.string.restart_scope_summary,
        ),
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            scopes.forEach { scope ->
                val checked = scope.packageName in selectedPackages
                RestartScopeRow(
                    scope = scope,
                    checked = checked,
                    enabled = !restarting,
                    onClick = {
                        selectedPackages = if (checked) {
                            selectedPackages - scope.packageName
                        } else {
                            selectedPackages + scope.packageName
                        }
                    },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                text = stringResource(R.string.cancel),
                onClick = onDismissRequest,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                enabled = !restarting,
            )
            TextButton(
                text = stringResource(R.string.confirm),
                onClick = { onConfirm(selectedPackages.toList()) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                enabled = selectedPackages.isNotEmpty() && !restarting,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun RestartScopeRow(
    scope: RestartScope,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val fallbackLabel = stringResource(scope.labelRes)
    val label = remember(context, scope.packageName, fallbackLabel) {
        resolvePackageLabel(context, scope.packageName) ?: fallbackLabel
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.headline1,
            )
        }
        Spacer(Modifier.width(12.dp))
        Checkbox(
            state = ToggleableState(checked),
            onClick = { if (enabled) onClick() },
        )
    }
}

private fun resolvePackageLabel(context: Context, packageName: String): String? =
    runCatching {
        val packageManager = context.packageManager
        val applicationInfo = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(applicationInfo)
            .toString()
            .takeIf { it.isNotBlank() && it != packageName }
    }.getOrNull()
