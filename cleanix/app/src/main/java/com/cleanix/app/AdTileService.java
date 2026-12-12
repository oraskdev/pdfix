package com.cleanix.app;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class AdTileService extends TileService {
 @Override public void onStartListening(){super.onStartListening();Tile t=getQsTile();if(t!=null){t.setState(Tile.STATE_ACTIVE);t.setLabel("Ads appeared");t.updateTile();}}
 @Override public void onClick(){super.onClick();final long when=System.currentTimeMillis();Runnable launch=()->{Intent i=new Intent(this,AdReviewActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(AdReviewActivity.EXTRA_WHEN,when);if(Build.VERSION.SDK_INT>=34){PendingIntent p=PendingIntent.getActivity(this,71,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);startActivityAndCollapse(p);}else startActivityAndCollapse(i);};if(isLocked())unlockAndRun(launch);else launch.run();}
}
