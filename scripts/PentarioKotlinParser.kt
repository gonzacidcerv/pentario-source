import com.intellij.openapi.util.Disposer
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtPsiFactory
import java.io.File

fun main(args: Array<String>) {
    val disposer = Disposer.newDisposable()
    try {
        val environment = KotlinCoreEnvironment.createForProduction(
            disposer, CompilerConfiguration(), EnvironmentConfigFiles.JVM_CONFIG_FILES)
        var errors = 0
        args.forEach { path ->
            val source = File(path)
            val psi = KtPsiFactory(environment.project).createFile(source.name, source.readText())
            val syntax = PsiTreeUtil.findChildrenOfType(psi, PsiErrorElement::class.java)
            syntax.forEach { item ->
                System.err.println("${source.name}:${item.textRange.startOffset}: ${item.errorDescription}")
                errors++
            }
            println("Kotlin PSI parse ${source.name}: ${syntax.size} syntax errors")
        }
        if (errors > 0) error("Syntax errors: $errors")
    } finally { Disposer.dispose(disposer) }
}
