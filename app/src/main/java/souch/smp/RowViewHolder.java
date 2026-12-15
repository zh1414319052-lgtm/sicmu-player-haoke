/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2015  Mathieu Souchaud
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package souch.smp;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public class RowViewHolder {
    public RowViewHolder(View view) {
        layout = view.findViewById(R.id.song_layout);
        branchLayout = (layout instanceof TreeBranchLayout) ? (TreeBranchLayout) layout : null;
        cardContainer = view.findViewById(R.id.row_card_container);
        playingBar = view.findViewById(R.id.curr_play_bar);
        text = view.findViewById(R.id.song_title);
        subtitle = view.findViewById(R.id.song_subtitle);
        image = view.findViewById(R.id.curr_play);
        duration = view.findViewById(R.id.song_duration);
        ratingStar = view.findViewById(R.id.rating_star);
        ratingStarsView = view.findViewById(R.id.rating_stars_view);
    }

    public LinearLayout layout;
    public TreeBranchLayout branchLayout;
    public LinearLayout cardContainer;
    public View playingBar;
    public TextView text;
    public TextView subtitle;
    public TextView duration;
    public ImageView image;
    public ImageView ratingStar;
    public MiniStarsView ratingStarsView;
}
