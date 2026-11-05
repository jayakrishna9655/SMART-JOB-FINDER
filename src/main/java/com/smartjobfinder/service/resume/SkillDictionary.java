package com.smartjobfinder.service.resume;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.smartjobfinder.dto.SkillDefinition;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class SkillDictionary {

    private static final Logger log = LoggerFactory.getLogger(SkillDictionary.class);

    private final List<SkillDefinition> skillDefinitions = new ArrayList<>();
    private final Map<SkillDefinition, List<Pattern>> compiledPatterns = new LinkedHashMap<>();

    @PostConstruct
    public void init() {
        try {
            ClassPathResource resource = new ClassPathResource("skills-dictionary.yml");
            ObjectMapper yamlReader = new ObjectMapper(new YAMLFactory());
            try (InputStream is = resource.getInputStream()) {
                Map<String, List<Map<String, Object>>> data = yamlReader.readValue(
                        is, new TypeReference<>() {}
                );
                List<Map<String, Object>> skillsRaw = data.get("skills");
                if (skillsRaw != null) {
                    for (Map<String, Object> map : skillsRaw) {
                        String name = (String) map.get("name");
                        String category = (String) map.get("category");
                        Boolean core = (Boolean) map.getOrDefault("core", false);
                        Integer weight = (Integer) map.getOrDefault("weight", 1);
                        @SuppressWarnings("unchecked")
                        List<String> synonyms = (List<String>) map.getOrDefault("synonyms", new ArrayList<>());

                        SkillDefinition skill = new SkillDefinition(name, category, core != null && core, weight != null ? weight : 1, synonyms);
                        skillDefinitions.add(skill);

                        // Compile word-boundary regex patterns for the canonical name and all synonyms
                        List<Pattern> patterns = new ArrayList<>();
                        Set<String> allTerms = new HashSet<>(synonyms);
                        allTerms.add(name);

                        for (String term : allTerms) {
                            String trimmed = term.trim();
                            if (!trimmed.isEmpty()) {
                                // Match term surrounded by non-alphanumeric chars or string boundaries
                                String regex = "(?i)(?<![a-zA-Z0-9])" + Pattern.quote(trimmed) + "(?![a-zA-Z0-9])";
                                patterns.add(Pattern.compile(regex));
                            }
                        }
                        compiledPatterns.put(skill, patterns);
                    }
                }
            }
            log.info("Initialized SkillDictionary with {} technical skills and compiled patterns.", skillDefinitions.size());
        } catch (Exception e) {
            log.error("Failed to load skills-dictionary.yml: {}", e.getMessage(), e);
            throw new RuntimeException("Could not initialize SkillDictionary", e);
        }
    }

    public List<SkillDefinition> getSkillDefinitions() {
        return Collections.unmodifiableList(skillDefinitions);
    }

    public Map<SkillDefinition, List<Pattern>> getCompiledPatterns() {
        return Collections.unmodifiableMap(compiledPatterns);
    }

    public Optional<SkillDefinition> findSkillByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return skillDefinitions.stream()
                .filter(s -> s.getName().equalsIgnoreCase(name.trim()))
                .findFirst();
    }
}

