# Changelog

## 1.0.1

### New
- Spanning tree (PVST+): root election, blocked ports drawn in amber, priorities, port cost, PortFast and BPDU guard
- EtherChannel: `channel-group N mode active|passive|desirable|auto|on`, `interface port-channel N`, `show etherchannel summary`
- Running vs startup config: `copy running-config startup-config`, `write memory`, `show startup-config`, `erase startup-config`, `reload`
- CDP: `show cdp neighbors [detail]`, `cdp run`, `cdp enable`
- Trunks: `switchport trunk allowed vlan` lists, native VLAN mismatch warnings
- `show logging`, `show interfaces [if]` (explains why a link is down), `show interfaces [if] switchport`,
  `show ip interface [if]`, `show ip ospf`, `show ip ospf interface [brief]`
- Undo and Redo in device windows and on the Lab Board (Ctrl+Z / Ctrl+Y)
- Lab Board: route, interface, VLAN, config and STP root goals, points, auto-check, hints toggle and Submit
- Save and Erase buttons for the startup config on router and switch Config tabs
- New in-game guides: Saving configs, Spanning tree, EtherChannel

### Fixed
- `encapsulation dot1Q 10` was rejected on routers, so router-on-a-stick couldn't be set up from the CLI

### Internal
- Device window actions split into one file per device type
- Integration tests that build small networks and ping across them
