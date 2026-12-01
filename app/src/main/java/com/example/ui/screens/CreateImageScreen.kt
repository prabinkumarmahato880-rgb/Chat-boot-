package com.example.ui.screens

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppLanguage
import com.example.model.ImageQualityOption
import com.example.model.ImageStyleOption
import com.example.model.SavedImage
import com.example.model.UiState
import com.example.util.BilingualStrings
import com.example.util.ImageUtils
import com.example.viewmodel.ImageGenUiState
import com.google.firebase.ai.type.AspectRatio
import kotlinx.coroutines.launch

private data class AspectChoice(val label: String, val ratio: AspectRatio)

private val aspectChoices = listOf(
    AspectChoice("1:1", AspectRatio.SQUARE_1x1),
    AspectChoice("16:9", AspectRatio.LANDSCAPE_16x9),
    AspectChoice("9:16", AspectRatio.PORTRAIT_9x16),
    AspectChoice("4:3", AspectRatio.LANDSCAPE_4x3),
    AspectChoice("3:4", AspectRatio.PORTRAIT_3x4)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateImageScreen(
    appLanguage: AppLanguage,
    initialPrompt: String?,
    imageGenState: ImageGenUiState,
    savedImagesState: UiState<List<SavedImage>>,
    onClearInitialPrompt: () -> Unit,
    onGenerateOrEdit: (String, ImageStyleOption, ImageQualityOption, AspectRatio, String, Bitmap?) -> Unit,
    onDeleteSavedImage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copy = BilingualStrings.forLanguage(appLanguage)

    var prompt by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(ImageStyleOption.CINEMATIC) }
    var selectedQuality by remember { mutableStateOf(ImageQualityOption.STANDARD_1K) }
    var selectedAspect by remember { mutableStateOf(aspectChoices.first()) }
    var editSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank()) {
            prompt = initialPrompt
            onClearInitialPrompt()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                editSourceBitmap = ImageUtils.loadScaledBitmapFromUri(context, uri)
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(
                        text = copy.generateImageTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Create in Nepali or English • Styles, 1K/2K/4K, & Photo Editing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Prompt & Edit Source Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            label = {
                                Text(
                                    if (editSourceBitmap != null) {
                                        "Edit instructions (Nepali or English)"
                                    } else {
                                        "Describe the image to create (Nepali or English)"
                                    }
                                )
                            },
                            placeholder = { Text("e.g., Create an image of Lord Shiva in the Himalayas") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("image_prompt_input")
                        )

                        // Optional Edit Image attachment
                        if (editSourceBitmap != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(8.dp)
                            ) {
                                Image(
                                    bitmap = editSourceBitmap!!.asImageBitmap(),
                                    contentDescription = "Source image for editing",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Editing attached image via Nano Banana 2.1",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { editSourceBitmap = null }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear edit image")
                                }
                            }
                        }

                        // Style Selector
                        Text(
                            text = "Art Style",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ImageStyleOption.entries) { style ->
                                FilterChip(
                                    selected = selectedStyle == style,
                                    onClick = { selectedStyle = style },
                                    label = { Text(style.label) },
                                    modifier = Modifier.testTag("style_chip_${style.name.lowercase()}")
                                )
                            }
                        }

                        // Quality / Resolution (1K, 2K, 4K) & Aspect Ratio
                        Text(
                            text = "Quality & Resolution",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ImageQualityOption.entries.forEach { quality ->
                                FilterChip(
                                    selected = selectedQuality == quality,
                                    onClick = { selectedQuality = quality },
                                    label = { Text(quality.label) },
                                    modifier = Modifier.testTag("quality_chip_${quality.sizeLabel}")
                                )
                            }
                        }

                        Text(
                            text = "Aspect Ratio",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            aspectChoices.forEach { aspect ->
                                FilterChip(
                                    selected = selectedAspect == aspect,
                                    onClick = { selectedAspect = aspect },
                                    label = { Text(aspect.label) },
                                    modifier = Modifier.testTag("aspect_chip_${aspect.label}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("pick_image_to_edit_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = "Pick photo to edit",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Photo")
                            }

                            Button(
                                onClick = {
                                    onGenerateOrEdit(
                                        prompt,
                                        selectedStyle,
                                        selectedQuality,
                                        selectedAspect.ratio,
                                        selectedAspect.label,
                                        editSourceBitmap
                                    )
                                },
                                enabled = prompt.isNotBlank() && imageGenState !is ImageGenUiState.Loading,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("generate_image_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (editSourceBitmap != null) "Apply Edit" else "Generate Image")
                            }
                        }
                    }
                }
            }

            // Active Generation Result
            item {
                when (val state = imageGenState) {
                    is ImageGenUiState.Idle -> {}
                    is ImageGenUiState.Loading -> {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Synthesizing ${selectedQuality.sizeLabel} artwork (30–60s)...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    is ImageGenUiState.Error -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Error: ${state.message}",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    is ImageGenUiState.Success -> {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Image(
                                    bitmap = state.bitmap.asImageBitmap(),
                                    contentDescription = state.prompt,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "${state.style.label} • ${state.quality.label} • ${state.modelUsed}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                val res = ImageUtils.saveBitmapToDeviceGallery(
                                                    context,
                                                    state.bitmap,
                                                    state.prompt
                                                )
                                                Toast.makeText(
                                                    context,
                                                    if (res.isSuccess) "Saved to Pictures/SmartAI" else "Save failed",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Save")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                ImageUtils.shareBitmap(context, state.bitmap, state.prompt)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Share")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            editSourceBitmap = state.bitmap
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit")
                                    }
                                    IconButton(
                                        onClick = {
                                            onGenerateOrEdit(
                                                state.prompt,
                                                state.style,
                                                state.quality,
                                                selectedAspect.ratio,
                                                state.aspectRatioLabel,
                                                null
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Personal Saved Gallery
            item {
                Text(
                    text = "Personal Gallery",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            when (savedImagesState) {
                is UiState.Loading -> {
                    item { Text("Loading gallery...", style = MaterialTheme.typography.bodySmall) }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = savedImagesState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                is UiState.Success -> {
                    val images = savedImagesState.data
                    if (images.isEmpty()) {
                        item {
                            Text(
                                text = "Generated artworks will appear here in your personal gallery.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(images.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { saved ->
                                    SavedImageTile(
                                        savedImage = saved,
                                        onEditClick = { bmp ->
                                            editSourceBitmap = bmp
                                            prompt = saved.prompt
                                        },
                                        onDeleteClick = { onDeleteSavedImage(saved.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SavedImageTile(
    savedImage: SavedImage,
    onEditClick: (Bitmap) -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var displayBitmap by remember(savedImage.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(savedImage.id, savedImage.localPath, savedImage.thumbnailBase64) {
        displayBitmap = ImageUtils.loadBitmapFromPath(savedImage.localPath)
            ?: ImageUtils.decodeBase64ToBitmap(savedImage.thumbnailBase64)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                val bmp = displayBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = savedImage.prompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onEditClick(bmp) }
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete saved image",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = savedImage.prompt,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${savedImage.style} • ${savedImage.quality}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (displayBitmap != null) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    ImageUtils.saveBitmapToDeviceGallery(
                                        context,
                                        displayBitmap!!,
                                        savedImage.prompt
                                    )
                                    Toast.makeText(context, "Saved to gallery", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Download",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
