package com.kriyaniti.Expense.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.ImagePagerAdapter;
import com.kriyaniti.Expense.utils.Sharing;

import java.util.ArrayList;
import java.util.Collections;

public class FullScreenImageFragment extends Fragment {

    private static final String IMAGES = "images", POSITION = "position", MESSAGE = "message";

    public static FullScreenImageFragment newInstance(ArrayList<String> images, int position, String shareMessage) {
        FullScreenImageFragment f = new FullScreenImageFragment();
        Bundle args = new Bundle();
        args.putStringArrayList(IMAGES, images);
        args.putInt(POSITION, position);
        args.putString(MESSAGE, shareMessage);
        f.setArguments(args);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View view = inflater.inflate(R.layout.fragment_fullscreen_pager, container, false);
        final ArrayList<String> images = requireArguments().getStringArrayList(IMAGES);
        final String message = requireArguments().getString(MESSAGE);
        ViewPager2 pager = view.findViewById(R.id.viewPager);
        ImagePagerAdapter adapter = new ImagePagerAdapter(requireContext(), images);
        adapter.setOnItemClickListener(position -> Sharing.photos(requireContext(), Collections.singletonList(images.get(position)), message));
        pager.setAdapter(adapter);
        pager.setCurrentItem(requireArguments().getInt(POSITION), false);
        view.findViewById(R.id.btnClose).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
        return view;
    }
}
