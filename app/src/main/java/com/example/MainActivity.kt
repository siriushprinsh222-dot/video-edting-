package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.model.AspectRatioPreset
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.GoutamEditorTheme
import com.example.viewmodel.EditorViewModel

private const val ROUTE_HOME = "home"
private const val ROUTE_EDITOR = "editor"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            GoutamEditorTheme {
                GoutamEditorApp()
            }
        }
    }
}

@Composable
fun GoutamEditorApp(
    viewModel: EditorViewModel = viewModel()
) {
    val navController = rememberNavController()
    val savedProjects by viewModel.savedProjects.collectAsStateWithLifecycle()
    val exportedFiles by viewModel.exportedFiles.collectAsStateWithLifecycle()

    val galleryNewProjectPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importVideoUris(uris)
            navController.navigate(ROUTE_EDITOR) {
                launchSingleTop = true
            }
        }
    }

    val filesNewProjectPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importVideoUris(uris)
            navController.navigate(ROUTE_EDITOR) {
                launchSingleTop = true
            }
        }
    }

    val photosNewProjectPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importPhotoUris(uris)
            navController.navigate(ROUTE_EDITOR) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(ROUTE_HOME) {
            HomeScreen(
                savedProjects = savedProjects,
                exportedFiles = exportedFiles,
                onOpenEmptyStudio = { preset ->
                    viewModel.createNewProject(
                        aspectRatio = preset,
                        title = "Edit #${savedProjects.size + 1}"
                    )
                    navController.navigate(ROUTE_EDITOR) {
                        launchSingleTop = true
                    }
                },
                onLaunchSampleProject = {
                    viewModel.createNewProject(
                        aspectRatio = AspectRatioPreset.PORTRAIT_9_16,
                        title = "Demo Reel #${savedProjects.size + 1}"
                    )
                    viewModel.addSampleStudioClip()
                    navController.navigate(ROUTE_EDITOR) {
                        launchSingleTop = true
                    }
                },
                onCreateAndPickGallery = { preset ->
                    viewModel.createNewProject(
                        aspectRatio = preset,
                        title = "Edit #${savedProjects.size + 1}"
                    )
                    galleryNewProjectPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                onCreateAndPickFiles = { preset ->
                    viewModel.createNewProject(
                        aspectRatio = preset,
                        title = "Edit #${savedProjects.size + 1}"
                    )
                    filesNewProjectPicker.launch(
                        arrayOf("video/mp4", "video/quicktime", "video/webm", "video/*")
                    )
                },
                onCreateFromPhotos = { preset ->
                    viewModel.createNewProject(
                        aspectRatio = preset,
                        title = "Photo Reel #${savedProjects.size + 1}"
                    )
                    photosNewProjectPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onOpenProject = { projectId ->
                    viewModel.openProject(projectId) { success ->
                        if (success) {
                            navController.navigate(ROUTE_EDITOR) {
                                launchSingleTop = true
                            }
                        }
                    }
                },
                onDeleteProject = { projectId ->
                    viewModel.deleteSavedProject(projectId)
                }
            )
        }

        composable(ROUTE_EDITOR) {
            EditorScreen(
                viewModel = viewModel,
                onBackToHome = {
                    viewModel.refreshExportedFiles()
                    navController.popBackStack(ROUTE_HOME, inclusive = false)
                }
            )
        }
    }
}
