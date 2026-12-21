"""
Tests for bluepulse_interference (run from bluepulse_windows: python -m unittest discover tests).
Copyright (C) 2026 Christopher Ferguson — GPL-3.0-or-later
"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import bluepulse_interference as bi  # noqa: E402

T0 = 1_700_000_000


def ap(bssid, ssid, ch, rssi, width=20, util=None, center=None):
    f = bi.frequency_of_24(ch)
    return bi.WifiAp(bssid, ssid, f, rssi, width, center or f, util)


def steady(start, seconds, pps, devices=10, rssi=-65):
    return [bi.ReceptionSecond(start + k, pps, pps * rssi, set(range(1, devices + 1))) for k in range(seconds)]


NETSH_NETWORKS = """
Interface name : Wi-Fi
There are 3 networks currently visible.

SSID 1 : Ferguson Home
    Network type            : Infrastructure
    Authentication          : WPA2-Personal
    Encryption              : CCMP
    BSSID 1                 : 3C:37:86:5A:10:21
         Signal             : 96%
         Radio type         : 802.11ax
         Band               : 2.4 GHz
         Channel            : 6
         Bss Load:
             Connected Stations:        9
             Channel Utilization:       148 (58 %)
             Medium Available Capacity: 0
         Basic rates (Mbps) : 1 2 5.5 11
         Other rates (Mbps) : 6 9 12 18 24 36 48 54
    BSSID 2                 : 3c:37:86:5a:10:22
         Signal             : 80%
         Radio type         : 802.11ax
         Band               : 5 GHz
         Channel            : 149
         Basic rates (Mbps) : 6 12 24

SSID 2 :
    Network type            : Infrastructure
    Authentication          : WPA2-Personal
    Encryption              : CCMP
    BSSID 1                 : a0:40:a0:7c:33:e8
         Signal             : 40%
         Radio type         : 802.11n
         Channel            : 1
         Bss Load:
             Connected Stations:        2
             Channel Utilization:       51
"""

NETSH_INTERFACES = """
There is 1 interface on the system:

    Name                   : Wi-Fi
    Description            : Intel(R) Wi-Fi 6 AX201 160MHz
    GUID                   : 0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0
    Physical address       : 8c:c6:81:00:11:22
    Interface type         : Primary
    State                  : connected
    SSID                   : Ferguson Home
    AP BSSID               : 3c:37:86:5a:10:21
    Band                   : 2.4 GHz
    Channel                : 6
    Network type           : Infrastructure
    Radio type             : 802.11ax
    Authentication         : WPA2-Personal
    Cipher                 : CCMP
    Connection mode        : Auto Connection
    Receive rate (Mbps)    : 286.8
    Transmit rate (Mbps)   : 286.8
    Signal                 : 96%
    Profile                : Ferguson Home

    Hosted network status  : Not available
"""

ROUTE_PRINT = """
IPv4 Route Table
===========================================================================
Active Routes:
Network Destination        Netmask          Gateway       Interface  Metric
          0.0.0.0          0.0.0.0      192.168.1.1     192.168.1.23     35
        127.0.0.0        255.0.0.0         On-link         127.0.0.1    331
"""


class WifiTests(unittest.TestCase):
    def test_nothing_around(self):
        r = bi.analyze([], [], None, [], T0)
        self.assertEqual("LOW", r.level)
        self.assertEqual([], r.sources)
        self.assertIsNone(r.best_channel)

    def test_strong_wide_busy_router_is_high(self):
        router = ap("aa:aa:aa:aa:aa:01", "Neighbors", 6, -42, width=40, util=60, center=2447)
        self.assertEqual("HIGH", bi.impact_of(bi.wifi_score(router)))
        s = bi.analyze([], [router], None, [], T0).sources[0]
        self.assertEqual("wifi", s.kind)
        self.assertEqual(("wifi", router.bssid), s.find)
        self.assertIn("40 MHz wide", s.detail)
        self.assertTrue(any("20 MHz" in f for f in s.fixes))

    def test_faint_and_5ghz_left_out(self):
        faint = ap("aa:aa:aa:aa:aa:02", "Far away", 1, -88)
        five = bi.WifiAp("aa:aa:aa:aa:aa:03", "Fast", 5180, -35, 80)
        self.assertEqual(0, bi.wifi_score(five))
        r = bi.analyze([], [faint, five], None, [], T0)
        self.assertEqual([], r.sources)
        self.assertEqual(1, len(r.wifi24))

    def test_best_channel(self):
        wifi = [ap("n1", "A", 1, -50), ap("n2", "B", 6, -55), ap("n3", "C", 6, -60), ap("n4", "D", 11, -82)]
        self.assertEqual(11, bi.analyze([], wifi, None, [], T0).best_channel)

    def test_own_24_link_points_to_5ghz_sibling(self):
        home = ap("11:22:33:44:55:66", "Fergusons", 6, -45, width=40, center=2447)
        home5 = bi.WifiAp("11:22:33:44:55:67", "Fergusons-5G", 5745, -52, 80)
        n1 = ap("aa:bb:cc:dd:ee:ff", "Neighbor", 1, -60)
        n6 = ap("aa:bb:cc:dd:ee:fe", "Other neighbor", 6, -70)
        own = bi.OwnWifiLink("Fergusons", "11:22:33:44:55:66", 2437, -45)
        r = bi.analyze([], [home, home5, n1, n6], own, [], T0)
        top = r.sources[0]
        self.assertEqual("own_wifi", top.kind)
        self.assertIn("Fergusons-5G", top.fixes[0])
        self.assertIn("wifi_settings", top.actions)
        self.assertEqual(1, sum(1 for s in r.sources if "11:22:33:44:55:66" in s.id or s.kind == "own_wifi"))
        self.assertIn("11:22:33:44:55:67", r.own_bssids)
        self.assertEqual(11, r.best_channel)
        self.assertTrue(any("channel to 11" in f for f in top.fixes))

    def test_own_5ghz_link_marks_routers_other_band(self):
        home24 = ap("11:22:33:44:55:66", "Fergusons", 11, -44)
        own = bi.OwnWifiLink("Fergusons_5G", "11:22:33:44:55:67", 5745, -50)
        r = bi.analyze([], [home24], own, [], T0)
        self.assertFalse(any(s.kind == "own_wifi" for s in r.sources))
        self.assertTrue(r.sources[0].title.startswith("Your router"))
        self.assertEqual(["router"], r.sources[0].actions)

    def test_channel_numbers(self):
        self.assertEqual(1, bi.channel_of(2412))
        self.assertEqual(14, bi.channel_of(2484))
        self.assertEqual(36, bi.channel_of(5180))
        self.assertEqual(2462, bi.frequency_of_24(11))


class BluetoothTests(unittest.TestCase):
    def test_chatty_close_device(self):
        loud = bi.BleEmitter("C4:7B:21:9E:04:5A", "Beacon", -38, 20)
        quiet = bi.BleEmitter("D8:3A:7C:55:19:E1", "Tag", -85, 2000)
        self.assertLessEqual(bi.ble_score(loud), 45)
        r = bi.analyze([loud, quiet], [], None, [], T0)
        self.assertEqual(1, len(r.sources))
        s = r.sources[0]
        self.assertEqual("ble:C4:7B:21:9E:04:5A", s.id)
        self.assertIn("50 packets a second", s.detail)

    def test_crowd(self):
        crowd = [bi.BleEmitter(f"AA:BB:CC:DD:EE:{i:02X}", f"Dev {i}", -80, 100) for i in range(14)]
        s = next(s for s in bi.analyze(crowd, [], None, [], T0).sources if s.kind == "crowd")
        self.assertEqual("14 Bluetooth devices nearby", s.title)


class BurstTests(unittest.TestCase):
    def test_burst_found_when_devices_return(self):
        h = steady(T0, 120, 30) + steady(T0 + 120, 8, 5, devices=3) + steady(T0 + 128, 30, 30)
        bursts = bi.detect_bursts(h, T0 + 158)
        self.assertEqual(1, len(bursts))
        self.assertEqual(8, bursts[0].duration_sec)
        self.assertTrue(80 <= bursts[0].loss_percent <= 85)
        self.assertFalse(bursts[0].ongoing)
        r = bi.analyze([], [], None, h, T0 + 158)
        self.assertEqual(("reception", ""), next(s for s in r.sources if s.kind == "bursts").find)

    def test_no_burst_when_devices_leave(self):
        h = steady(T0, 120, 30) + steady(T0 + 120, 8, 5, devices=3) + \
            [bi.ReceptionSecond(T0 + 128 + k, 30, 30 * -65, set(range(50, 61))) for k in range(30)]
        self.assertEqual([], bi.detect_bursts(h, T0 + 158))

    def test_no_burst_when_carried_away(self):
        h = steady(T0, 120, 30, rssi=-60) + steady(T0 + 120, 8, 5, devices=3, rssi=-88) + steady(T0 + 128, 30, 30, rssi=-60)
        self.assertEqual([], bi.detect_bursts(h, T0 + 158))

    def test_short_dip_ignored(self):
        h = steady(T0, 120, 30) + steady(T0 + 120, 2, 2) + steady(T0 + 122, 30, 30)
        self.assertEqual([], bi.detect_bursts(h, T0 + 152))

    def test_ongoing(self):
        h = steady(T0, 120, 30) + steady(T0 + 120, 6, 6, devices=4)
        b = bi.detect_bursts(h, T0 + 126)
        self.assertTrue(b[0].ongoing)
        self.assertEqual(20, bi.reception_now(h, T0 + 126).percent_of_normal)
        self.assertEqual("Interference happening right now", bi.analyze([], [], None, h, T0 + 126).sources[0].title)

    def test_invalid_seconds_ignored(self):
        h = steady(T0, 120, 30) + [bi.ReceptionSecond(T0 + 120 + k, 0, 0, set(), False) for k in range(20)] + \
            steady(T0 + 140, 30, 30)
        self.assertEqual([], bi.detect_bursts(h, T0 + 170))

    def test_meter_keeps_seconds_invalid_until_a_tick_says_otherwise(self):
        m = bi.ReceptionMeter()
        m.tick(T0, False)  # the scan just started
        m.record("A", -60, T0 + 1)
        m.record("A", -60, T0 + 2)  # closes the previous second without a tick
        self.assertFalse(m.history()[-1].valid)
        m.tick(T0 + 2.5, True)
        m.record("A", -60, T0 + 3)
        self.assertTrue(m.history()[-1].valid)

    def test_meter_fills_silent_seconds(self):
        m = bi.ReceptionMeter()
        m.record("A", -60, T0)
        m.record("B", -70, T0 + 0.1)
        m.tick(T0 + 3.1, True)
        h = m.history()
        self.assertEqual(3, len(h))
        self.assertEqual(2, h[0].packets)
        self.assertEqual(2, len(h[0].devices))
        self.assertEqual([0, 0], [h[1].packets, h[2].packets])


class NetshTests(unittest.TestCase):
    def test_networks(self):
        aps = bi.parse_netsh_networks(NETSH_NETWORKS, now=T0)
        self.assertEqual(3, len(aps))
        home = aps[0]
        self.assertEqual("3c:37:86:5a:10:21", home.bssid)
        self.assertEqual("Ferguson Home", home.ssid)
        self.assertEqual(2437, home.frequency_mhz)
        self.assertEqual(-52, home.rssi)
        self.assertEqual(58, home.channel_utilization)
        self.assertEqual(9, home.station_count)
        self.assertEqual(5745, aps[1].frequency_mhz)
        hidden = aps[2]
        self.assertEqual("", hidden.ssid)
        self.assertEqual("Hidden network", hidden.display_name)
        self.assertEqual(2412, hidden.frequency_mhz)  # no Band line (Windows 10): channel 1 is 2.4 GHz
        self.assertEqual(20, hidden.channel_utilization)  # 51 of 255

    def test_interfaces(self):
        link = bi.parse_netsh_interfaces(NETSH_INTERFACES)
        self.assertEqual("Ferguson Home", link.ssid)
        self.assertEqual("3c:37:86:5a:10:21", link.bssid)
        self.assertEqual(2437, link.frequency_mhz)
        self.assertEqual(-52, link.rssi)
        self.assertIsNone(bi.parse_netsh_interfaces(NETSH_INTERFACES.replace("connected", "disconnected")))

    def test_end_to_end_from_netsh(self):
        r = bi.analyze([], bi.parse_netsh_networks(NETSH_NETWORKS, T0), bi.parse_netsh_interfaces(NETSH_INTERFACES), [], T0)
        top = r.sources[0]
        self.assertEqual("own_wifi", top.kind)
        self.assertIn("This PC's Wi-Fi is on 2.4 GHz", top.title)
        self.assertIn("“Ferguson Home” (5 GHz)", top.fixes[0])

    def test_location_message_and_gateway(self):
        msg = ("Network shell commands need location permission to access WLAN information. Turn on Location "
               "services on the Location page in Privacy & security settings.")
        self.assertTrue(bi.netsh_needs_location(msg))
        self.assertFalse(bi.netsh_needs_location(NETSH_NETWORKS))
        self.assertEqual("192.168.1.1", bi.parse_default_gateway(ROUTE_PRINT))


if __name__ == "__main__":
    unittest.main()
