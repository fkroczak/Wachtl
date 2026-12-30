package de.wachtl.scan.scan

/**
 * Die OID-Zweige, die für Ports, VLANs und Nachbarn gebraucht werden.
 *
 * Alles aus Standard-MIBs, nicht herstellerspezifisch: Damit antworten UniFi-Switches
 * ebenso wie Huawei, Cisco, HPE, Netgear oder TP-Link, soweit sie SNMP anbieten.
 */
internal object Mib {

    // IF-MIB: die Schnittstellen selbst
    const val IF_DESCR = "1.3.6.1.2.1.2.2.1.2"
    const val IF_TYPE = "1.3.6.1.2.1.2.2.1.3"
    const val IF_OPER_STATUS = "1.3.6.1.2.1.2.2.1.8"
    const val IF_NAME = "1.3.6.1.2.1.31.1.1.1.1"
    const val IF_HIGH_SPEED = "1.3.6.1.2.1.31.1.1.1.15"

    /** Die Beschriftung, die der Administrator vergeben hat. Oft die beste Auskunft. */
    const val IF_ALIAS = "1.3.6.1.2.1.31.1.1.1.18"

    // BRIDGE-MIB: Bridge-Port auf Schnittstelle, und die Adresstabelle
    const val DOT1D_BASE_PORT_IF_INDEX = "1.3.6.1.2.1.17.1.4.1.2"
    const val DOT1D_TP_FDB_PORT = "1.3.6.1.2.1.17.4.3.1.2"

    // Q-BRIDGE-MIB: VLANs und die Adresstabelle je VLAN
    const val DOT1Q_TP_FDB_PORT = "1.3.6.1.2.1.17.7.1.2.2.1.2"
    const val DOT1Q_PVID = "1.3.6.1.2.1.17.7.1.4.5.1.1"
    const val DOT1Q_VLAN_STATIC_NAME = "1.3.6.1.2.1.17.7.1.4.3.1.1"
    const val DOT1Q_VLAN_EGRESS_PORTS = "1.3.6.1.2.1.17.7.1.4.3.1.2"
    const val DOT1Q_VLAN_UNTAGGED_PORTS = "1.3.6.1.2.1.17.7.1.4.3.1.4"

    // LLDP-MIB: wer hängt an welchem Port
    const val LLDP_LOC_PORT_ID = "1.0.8802.1.1.2.1.3.7.1.3"
    const val LLDP_LOC_PORT_DESC = "1.0.8802.1.1.2.1.3.7.1.4"
    const val LLDP_REM_CHASSIS_ID = "1.0.8802.1.1.2.1.4.1.1.5"
    const val LLDP_REM_PORT_ID = "1.0.8802.1.1.2.1.4.1.1.7"
    const val LLDP_REM_PORT_DESC = "1.0.8802.1.1.2.1.4.1.1.8"
    const val LLDP_REM_SYS_NAME = "1.0.8802.1.1.2.1.4.1.1.9"
    const val LLDP_REM_SYS_DESC = "1.0.8802.1.1.2.1.4.1.1.10"

    /** IP-MIB: die ARP-Tabelle eines Routers – darüber wird aus einer MAC eine IP. */
    const val IP_NET_TO_MEDIA_PHYS = "1.3.6.1.2.1.4.22.1.2"

    /** Schnittstellenarten, die kein echter Port sind. */
    val VIRTUAL_IF_TYPES = setOf(24, 53, 131, 136, 161, 1, 23)
}
