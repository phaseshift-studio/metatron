/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron;

import dev.langchain4j.model.ollama.OllamaModels;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.platform.commons.util.AnnotationUtils;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Optional;

/*
 * @SkipWhenOllamaModelUnavailable("qwen3:8b")
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(SkipWhenOllamaModelUnavailable.ModelAvailabilityCondition.class)
public @interface SkipWhenOllamaModelUnavailable {
    String value();

    String host() default "http://localhost:11434";

    class ModelAvailabilityCondition implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(final ExtensionContext context) {
            final Optional<SkipWhenOllamaModelUnavailable> annotation =
                    context.getElement().flatMap(el -> AnnotationUtils.findAnnotation(el, SkipWhenOllamaModelUnavailable.class));

            return annotation.map(a -> {
                try {
                    final OllamaModels models = OllamaModels.builder().baseUrl(a.host()).build();
                    final boolean available = models.availableModels().content().stream()
                            .filter(m -> a.value().equals(m.getModel()))
                            .anyMatch(m -> {
                                try {
                                    models.modelCard(m.getName()).content();
                                    return true;
                                } catch (final Exception e) {
                                    return false;
                                }
                            });
                    return available
                            ? ConditionEvaluationResult.enabled("Ollama model " + a.value() + " is available.")
                            : ConditionEvaluationResult.disabled("Ollama model " + a.value() + " is unavailable, skipping test.");
                } catch (final Exception e) {
                    return ConditionEvaluationResult.disabled("Ollama model " + a.value() + " is unavailable, skipping test.");
                }
            }).orElse(ConditionEvaluationResult.enabled("No model condition found"));
        }
    }
}
