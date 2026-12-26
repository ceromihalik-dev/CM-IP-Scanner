package de.cm.ipscanner;

import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.os.Build;
import java.net.Inet4Address;
import java.net.InetAddress;

final class WifiLan {
    final Network network;
    final Ipv4Plan plan;
    final String gateway;
    final boolean localDns;

    private WifiLan(Network network, LinkProperties lp, Ipv4Plan plan) {
        this.network = network;
        this.plan = plan;
        InetAddress gw = null;
        for (RouteInfo route : lp.getRoutes()) {
            InetAddress next = route.getGateway();
            if (route.isDefaultRoute() && next instanceof Inet4Address && !next.isAnyLocalAddress()) {
                gw = next;
                break;
            }
        }
        gateway = gw == null ? "" : gw.getHostAddress();
        localDns = gw != null && !gateway.equals(plan.local) && plan.containsHost(gateway)
                && lp.getDnsServers().contains(gw)
                && (Build.VERSION.SDK_INT < 28 || !lp.isPrivateDnsActive());
    }

    boolean sameAs(WifiLan other) {
        return other != null && network.equals(other.network)
                && plan.local.equals(other.plan.local) && plan.actualCidr.equals(other.plan.actualCidr)
                && gateway.equals(other.gateway) && localDns == other.localDns;
    }

    private static boolean wifi(NetworkCapabilities caps) {
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
    }

    // Auch lokale WLANs ohne Internetzugang sind nutzbar. Es gibt keinen Mobilfunk-Fallback.
    @SuppressWarnings("deprecation")
    static WifiLan current(ConnectivityManager cm) {
        Network net = cm.getActiveNetwork();
        NetworkCapabilities active = net == null ? null : cm.getNetworkCapabilities(net);
        if (active != null && active.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            throw new IllegalStateException("Bei aktivem VPN pausiert die WLAN-Suche.");
        }
        if (!wifi(active)) {
            net = null;
            for (Network candidate : cm.getAllNetworks()) {
                if (wifi(cm.getNetworkCapabilities(candidate))) {
                    if (net != null) throw new IllegalStateException("Mehrere WLANs aktiv. Wähle ein eindeutiges WLAN.");
                    net = candidate;
                }
            }
        }
        if (net == null) throw new IllegalStateException("Verbinde dein Smartphone mit einem WLAN.");
        LinkProperties lp = cm.getLinkProperties(net);
        if (lp == null) throw new IllegalStateException("Warte auf die WLAN-Verbindung.");
        for (LinkAddress link : lp.getLinkAddresses()) {
            if (!(link.getAddress() instanceof Inet4Address)) continue;
            try {
                Ipv4Plan plan = Ipv4Plan.create(link.getAddress().getHostAddress(), link.getPrefixLength());
                return new WifiLan(net, lp, plan);
            } catch (IllegalArgumentException notPrivate) {
                // Nächste IP dieser Verbindung prüfen.
            }
        }
        throw new IllegalStateException("Dieses WLAN hat keine unterstützte private IPv4-Adresse.");
    }
}
