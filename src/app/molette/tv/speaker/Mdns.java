// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import app.molette.tv.Journal;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Finds Sonos players the way the Sonos app does, which works with UPnP turned off. From Pochette. */
public final class Mdns implements Speakers.Finder {
    private final Context context;

    public Mdns(Context c) { context = c.getApplicationContext(); }

    @Override public synchronized List<String> find() {
        List<String> hosts = new ArrayList<>();
        NsdManager nsd = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        if (nsd == null) return hosts;
        final List<NsdServiceInfo> found = new ArrayList<>();
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String type, int error) {}
            @Override public void onStopDiscoveryFailed(String type, int error) {}
            @Override public void onDiscoveryStarted(String type) {}
            @Override public void onDiscoveryStopped(String type) {}
            @Override public void onServiceFound(NsdServiceInfo s) { synchronized (found) { found.add(s); } }
            @Override public void onServiceLost(NsdServiceInfo s) {}
        };
        try {
            nsd.discoverServices("_sonos._tcp", NsdManager.PROTOCOL_DNS_SD, listener);
            Thread.sleep(2500);
            nsd.stopServiceDiscovery(listener);
            List<NsdServiceInfo> all;
            synchronized (found) { all = new ArrayList<>(found); }
            long end = System.nanoTime() + 5000000000L;
            for (NsdServiceInfo s : all) { // one at a time, or it refuses
                long left = (end - System.nanoTime()) / 1000000;
                if (left <= 0) break;
                final CountDownLatch done = new CountDownLatch(1);
                final InetAddress[] at = new InetAddress[1];
                nsd.resolveService(s, new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo i, int error) { done.countDown(); }
                    @Override public void onServiceResolved(NsdServiceInfo i) {
                        at[0] = i.getHost();
                        done.countDown();
                    }
                });
                done.await(Math.min(left, 2000), TimeUnit.MILLISECONDS);
                String host = at[0] == null ? "" : at[0].getHostAddress();
                if (Speakers.isAddress(host) && !hosts.contains(host)) hosts.add(host);
            }
        } catch (InterruptedException | RuntimeException e) {
            Journal.add("Can't search with mDNS: " + e);
        }
        return hosts;
    }
}
