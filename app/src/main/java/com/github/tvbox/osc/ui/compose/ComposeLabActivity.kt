package com.github.tvbox.osc.ui.compose

import android.os.Bundle
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.doOnAttach
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.compose.LocalPlatformContext
import com.github.tvbox.osc.R
import java.io.IOException
import com.lzy.okgo.OkGo
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import me.jessyan.autosize.internal.CancelAdapt

class ComposeLabActivity : ComponentActivity(), CancelAdapt {
    private var posterServer: PosterServer? = null
    private var posterPort by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context).components {
                add(OkHttpNetworkFetcherFactory(callFactory = { OkGo.getInstance().okHttpClient }))
            }.build()
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { LabScreen(posterPort) } }
        window.decorView.doOnAttach { view -> view.windowInsetsController?.hide(WindowInsets.Type.systemBars()) }
    }

    override fun onStart() {
        super.onStart()
        val server = PosterServer { resources.openRawResource(R.drawable.app_banner) }
        try {
            server.start()
            posterServer = server
            posterPort = server.listeningPort
        } catch (error: IOException) {
            server.stop()
            android.util.Log.w("ComposeLab", "无法启动回环海报服务", error)
        }
    }

    override fun onStop() {
        posterPort = null
        posterServer?.stop()
        posterServer = null
        super.onStop()
    }
}

internal enum class PosterSample(val title: String) {
    Network("网络海报"), Local("本地海报"), Failure("失败兜底");

    fun model(port: Int?): Any? = when (this) {
        Network -> port?.let { "http://127.0.0.1:$it/poster.png" }
        Local -> R.drawable.app_bg
        Failure -> port?.let { "http://127.0.0.1:$it/invalid-image" }
    }
}

@Composable
private fun LabScreen(posterPort: Int?) {
    val haze = rememberHazeState()
    val firstCard = remember { FocusRequester() }
    var glass by rememberSaveable { mutableStateOf(true) }
    var confirmations by rememberSaveable { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(20.dp)
    val style = remember {
        GlassStyle {
            shape(RoundedCornerShape(20.dp))
            optics { copy(blurRadius = OpticalSizeValue.Fixed(16.dp)) }
            tint(Color(0x44163248))
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B1822))) {
        MovingBackdrop(Modifier.fillMaxSize().then(if (glass) Modifier.hazeSource(haze) else Modifier))
        Column(
            Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Row(
                Modifier.fillMaxWidth().then(
                    if (glass) Modifier.hazeGlass(HazeInput.Backdrop(haze), style)
                    else Modifier.background(Color(0xFF223749), shape)
                ).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("电视界面验证", fontSize = 24.sp, color = Color.White)
                    Text("方向键选海报，确认键加载 · 已确认 $confirmations 次", fontSize = 14.sp, color = Color.White)
                }
                Button(onClick = { glass = !glass }) { Text(if (glass) "玻璃效果已开" else "玻璃效果已关") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PosterSample.entries.forEachIndexed { index, sample ->
                    val focus = if (index == 0) Modifier.focusRequester(firstCard) else Modifier
                    PosterCard(sample, posterPort, Modifier.weight(1f).then(focus)) { confirmations++ }
                }
            }
        }
    }
    LaunchedEffect(Unit) { firstCard.requestFocus() }
}

@Composable
private fun MovingBackdrop(modifier: Modifier) {
    val phase = rememberInfiniteTransition(label = "背景移动").animateFloat(
        initialValue = 0.05f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(4400, easing = LinearEasing), RepeatMode.Reverse),
        label = "光斑位置",
    )
    val background = remember {
        Brush.linearGradient(listOf(Color(0xFF10283D), Color(0xFF214650), Color(0xFF121D36)))
    }
    Canvas(modifier) {
        drawRect(background)
        val x = size.width * phase.value
        drawCircle(Color(0xFF258B9C), size.height * 0.32f, Offset(x, size.height * 0.28f))
        drawCircle(Color(0xFF906345), size.height * 0.20f, Offset(size.width - x, size.height * 0.60f))
    }
}

@Composable
private fun PosterCard(sample: PosterSample, posterPort: Int?, modifier: Modifier, onConfirm: () -> Unit) {
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    Card(
        onClick = { attempt++; onConfirm() },
        modifier = modifier,
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
    ) {
        val model = sample.model(posterPort)
        key(attempt, model) {
            val placeholder = painterResource(R.drawable.icon_img_placeholder)
            var status by remember { mutableStateOf(if (attempt == 0) "占位图 · 等待确认" else "加载中") }
            Box(Modifier.fillMaxWidth().height(104.dp).background(Color(0xFF172735)), contentAlignment = Alignment.Center) {
                if (attempt == 0) {
                    Image(placeholder, "占位图", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                } else {
                    val context = LocalPlatformContext.current
                    val request = remember(context, model) {
                        ImageRequest.Builder(context).data(model)
                            .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = sample.title,
                        placeholder = placeholder,
                        fallback = painterResource(R.drawable.icon_empty),
                        error = painterResource(R.drawable.icon_empty),
                        onSuccess = { status = "已加载" },
                        onError = { status = "加载失败 · 已显示兜底图" },
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            Column(Modifier.fillMaxWidth().background(Color(0xFF152B3B)).padding(10.dp)) {
                Text(sample.title, fontSize = 17.sp, color = Color.White)
                Text(status, fontSize = 13.sp, color = Color(0xFFBFD2D9))
            }
        }
    }
}
