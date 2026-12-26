package dev.flowtype.voice

import android.content.Context
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.BuiltinNpuAcceleratorProvider
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import com.google.ai.edge.litert.TensorType
import java.io.File

/** Shared LiteRT setup: accelerator, CPU threads and caches. Owns all it hands out and frees it on [close]. */
internal class LiteRt private constructor(context: Context, private val backend: Backend, private val options: EngineOptions) : AutoCloseable {
    private val accelerator = when (backend) {
        Backend.CPU -> Accelerator.CPU
        Backend.GPU -> Accelerator.GPU
        Backend.NPU -> Accelerator.NPU
    }
    private val cache = if (options.cache) VoiceEngines.cacheFolder(context) else null
    private val environment: Environment =
        if (backend == Backend.NPU) Environment.create(BuiltinNpuAcceleratorProvider(context)) else Environment.create()
    private val models = mutableListOf<CompiledModel>()
    private val buffers = mutableListOf<TensorBuffer>()
    val threads = options.threads

    /** [onAccelerator] false keeps small models (front end, decoder) on the CPU. */
    fun load(file: File, onAccelerator: Boolean = true): CompiledModel {
        val chosen = if (onAccelerator) accelerator else Accelerator.CPU
        val settings = CompiledModel.Options(setOf(Accelerator.CPU, chosen))
        settings.cpuOptions = CompiledModel.CpuOptions(
            numThreads = threads,
            xnnPackWeightCachePath = cache?.let { File(it, "${file.name}.xnn").path },
        )
        when (chosen) {
            Accelerator.GPU -> settings.gpuOptions = CompiledModel.GpuOptions(
                precision = if (options.fullPrecision) CompiledModel.GpuOptions.Precision.FP32 else CompiledModel.GpuOptions.Precision.FP16,
                constantTensorSharing = true,
                serializationDir = cache?.path,
                modelCacheKey = cache?.let { file.name },
                serializeProgramCache = cache?.let { true },
            )
            Accelerator.NPU -> settings.qualcommOptions = CompiledModel.QualcommOptions(
                htpPerformanceMode = CompiledModel.QualcommOptions.HtpPerformanceMode.BURST,
            )
            else -> Unit
        }
        return CompiledModel.create(file.path, settings, environment).also { models += it }
    }

    fun inputs(model: CompiledModel, signature: String) = model.createInputBuffers(signature).also { buffers += it }
    fun outputs(model: CompiledModel, signature: String) = model.createOutputBuffers(signature).also { buffers += it }
    fun input(model: CompiledModel, name: String, signature: String) = model.createInputBuffer(name, signature).also { buffers += it }
    fun output(model: CompiledModel, name: String, signature: String) = model.createOutputBuffer(name, signature).also { buffers += it }

    /** How much of [main] the chosen accelerator took, as LiteRT reports it. */
    fun describe(main: CompiledModel): String = when {
        backend == Backend.CPU -> "cpu"
        runCatching { main.isNonCpuFullyAccelerated() }.getOrDefault(false) -> "${backend.name.lowercase()} (fully)"
        else -> "${backend.name.lowercase()} (partly, rest on cpu)"
    }

    override fun close() {
        buffers.forEach { runCatching { it.close() } }
        models.forEach { runCatching { it.close() } }
        buffers.clear()
        models.clear()
        runCatching { environment.close() }
    }

    companion object {
        /** Opens LiteRT for [load], and closes it again if that fails. */
        fun <T> use(context: Context, backend: Backend, options: EngineOptions, load: (LiteRt) -> T): T {
            val runtime = LiteRt(context, backend, options)
            return try {
                load(runtime)
            } catch (e: Throwable) {
                runtime.close()
                throw e
            }
        }
    }
}

internal fun TensorType.numElements(): Int = layout!!.dimensions.fold(1, Int::times)

/** The position of the largest of [values] in [from] until [to]. */
internal fun argmax(values: FloatArray, from: Int, to: Int): Int {
    var best = from
    for (i in from + 1 until to) if (values[i] > values[best]) best = i
    return best
}
