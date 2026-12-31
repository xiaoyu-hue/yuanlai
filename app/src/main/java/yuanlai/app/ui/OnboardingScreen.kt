package yuanlai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.QuietButton

/**
 * 首次启动频道选择：仅此一个引导动作，可跳过。
 * 跳过时使用全部频道，发现页不做优先排序。
 */
@Composable
fun OnboardingScreen(onDone: (Set<String>) -> Unit) {
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = YuanlaiSpacing.page),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("源来", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Text(
            "开源可以这样逛。先选几个感兴趣的频道，" +
                "发现页会优先呈现这些内容。之后随时能在「我的」里改。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(YuanlaiSpacing.section))
        ChannelChips(selected = selected, onChange = { selected = it })
        Spacer(Modifier.height(YuanlaiSpacing.xxl))
        PrimaryButton(
            text = if (selected.isEmpty()) "开始逛逛" else "就这些，开始逛逛",
            onClick = { onDone(selected) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(YuanlaiSpacing.s))
        QuietButton(
            text = "跳过",
            onClick = { onDone(emptySet()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
