package com.example.data

import com.example.model.VideoProject
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class ProjectSummary(
    val id: String,
    val title: String,
    val updatedAtMs: Long,
    val totalDurationMs: Long,
    val clipCount: Int,
    val aspectRatioName: String,
    val thumbnailPath: String?
)

class ProjectRepository(private val dao: ProjectDao) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(VideoProject::class.java)

    val allProjects: Flow<List<ProjectSummary>> = dao.observeAllProjects().map { entities ->
        entities.map { entity ->
            ProjectSummary(
                id = entity.id,
                title = entity.title,
                updatedAtMs = entity.updatedAtMs,
                totalDurationMs = entity.totalDurationMs,
                clipCount = entity.clipCount,
                aspectRatioName = entity.aspectRatioName,
                thumbnailPath = entity.thumbnailPath
            )
        }
    }

    suspend fun saveProject(project: VideoProject) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updated = project.copy(
            updatedAtMs = now,
            thumbnailPath = project.clips.firstOrNull()?.thumbnailPath ?: project.thumbnailPath
        )
        val json = adapter.toJson(updated)
        val entity = ProjectEntity(
            id = updated.id,
            title = updated.title,
            updatedAtMs = updated.updatedAtMs,
            totalDurationMs = updated.totalDurationMs,
            clipCount = updated.clips.size,
            aspectRatioName = updated.aspectRatio.label,
            thumbnailPath = updated.thumbnailPath,
            projectJson = json
        )
        dao.upsertProject(entity)
    }

    suspend fun loadProject(projectId: String): VideoProject? = withContext(Dispatchers.IO) {
        val entity = dao.getProjectById(projectId) ?: return@withContext null
        runCatching { adapter.fromJson(entity.projectJson) }.getOrNull()
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        dao.deleteProjectById(projectId)
    }
}
