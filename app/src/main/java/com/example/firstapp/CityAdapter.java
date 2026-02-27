package com.example.firstapp;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import java.util.List;

public class CityAdapter extends ArrayAdapter<CityResult> {

    private final List<CityResult> shownCities;

    public CityAdapter(Context context, List<CityResult> shownCities) {
        super(context, 0, shownCities);
        this.shownCities = shownCities;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        if (convertView == null)
            convertView = LayoutInflater.from(getContext()).inflate(R.layout.item_city, parent, false);
        CityResult city = shownCities.get(position);
        ((TextView) convertView.findViewById(R.id.tvCityName)).setText(city.displayName);
        ((TextView) convertView.findViewById(R.id.tvCityLabel)).setText(city.fullLabel);
        return convertView;
    }
}