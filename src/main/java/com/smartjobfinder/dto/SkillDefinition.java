package com.smartjobfinder.dto;

import java.util.ArrayList;
import java.util.List;

public class SkillDefinition {

    private String name;
    private String category;
    private boolean core;
    private int weight = 1;
    private List<String> synonyms = new ArrayList<>();

    public SkillDefinition() {
    }

    public SkillDefinition(String name, String category, boolean core, int weight, List<String> synonyms) {
        this.name = name;
        this.category = category;
        this.core = core;
        this.weight = weight;
        this.synonyms = synonyms;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public boolean isCore() {
        return core;
    }

    public void setCore(boolean core) {
        this.core = core;
    }

    public int getWeight() {
        return weight;
    }

    public void setWeight(int weight) {
        this.weight = weight;
    }

    public List<String> getSynonyms() {
        return synonyms;
    }

    public void setSynonyms(List<String> synonyms) {
        this.synonyms = synonyms;
    }
}

