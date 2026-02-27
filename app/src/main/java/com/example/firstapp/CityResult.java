package com.example.firstapp;

public class CityResult {
    String displayName;
    String fullLabel;
    String slug;
    int id;

    CityResult(String displayName, String fullLabel, String slug, int id) {
        this.displayName = displayName;
        this.fullLabel = fullLabel;
        this.slug = slug;
        this.id = id;
    }
}