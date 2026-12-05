// Announces the stand-in server (standin.py) with multicast DNS the way a real OpenPres server
// does, so the app lists it under "On this Wi-Fi". It runs on the emulator itself: the emulator
// doesn't pass multicast through from the computer it runs on. Built by screenshots.yaml:
//
//	CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -o announce scripts/screenshots/announce.go
//	announce <name> <ipv4> <port>     the name without dots; the address phones should use
package main

import (
	"encoding/binary"
	"log"
	"net"
	"os"
	"strconv"
	"strings"
	"syscall"
	"time"
)

const (
	service = "_openpres._tcp.local."
	host    = "openpres-standin.local."
	// SO_REUSEPORT on Linux: the phone's own mDNS listens on port 5353 too.
	reusePort = 0xf
)

var group = [4]byte{224, 0, 0, 251}

func main() {
	usage := "usage: announce <name> <ipv4> <port>"
	if len(os.Args) != 4 || strings.Contains(os.Args[1], ".") {
		log.Fatal(usage)
	}
	ip := net.ParseIP(os.Args[2]).To4()
	port, err := strconv.Atoi(os.Args[3])
	if ip == nil || err != nil || port < 1 || port > 65535 {
		log.Fatal(usage)
	}
	packet := response(os.Args[1], ip, uint16(port))

	fd, err := syscall.Socket(syscall.AF_INET, syscall.SOCK_DGRAM, syscall.IPPROTO_UDP)
	must(err)
	must(syscall.SetsockoptInt(fd, syscall.SOL_SOCKET, syscall.SO_REUSEADDR, 1))
	_ = syscall.SetsockoptInt(fd, syscall.SOL_SOCKET, reusePort, 1)
	must(syscall.Bind(fd, &syscall.SockaddrInet4{Port: 5353}))
	// Sent to the group and heard on this device: that's where the phone's mDNS listens.
	must(syscall.SetsockoptInt(fd, syscall.IPPROTO_IP, syscall.IP_MULTICAST_LOOP, 1))
	must(syscall.SetsockoptInt(fd, syscall.IPPROTO_IP, syscall.IP_MULTICAST_TTL, 255))

	// A question about OpenPres servers is answered straight away; otherwise every second.
	asked := make(chan bool, 1)
	go func() {
		buffer := make([]byte, 9000)
		for {
			n, _, err := syscall.Recvfrom(fd, buffer, 0)
			if err != nil || n < 12 || buffer[2]&0x80 != 0 {
				continue
			}
			if strings.Contains(string(buffer[12:n]), "_openpres") {
				select {
				case asked <- true:
				default:
				}
			}
		}
	}()

	joined := map[[4]byte]bool{}
	tick := time.NewTicker(time.Second)
	for {
		for _, a := range addresses() {
			if !joined[a] {
				err := syscall.SetsockoptIPMreq(fd, syscall.IPPROTO_IP, syscall.IP_ADD_MEMBERSHIP, &syscall.IPMreq{Multiaddr: group, Interface: a})
				joined[a] = err == nil
				log.Printf("on %v: joined %v", net.IP(a[:]), err == nil)
			}
			if err := syscall.SetsockoptInet4Addr(fd, syscall.IPPROTO_IP, syscall.IP_MULTICAST_IF, a); err != nil {
				continue
			}
			if err := syscall.Sendto(fd, packet, 0, &syscall.SockaddrInet4{Port: 5353, Addr: group}); err != nil {
				log.Printf("on %v: %v", net.IP(a[:]), err)
			}
		}
		select {
		case <-asked:
		case <-tick.C:
		}
	}
}

// The device's IPv4 addresses that can multicast (Wi-Fi, and any other network it's on).
func addresses() [][4]byte {
	var list [][4]byte
	interfaces, _ := net.Interfaces()
	for _, i := range interfaces {
		if i.Flags&net.FlagUp == 0 || i.Flags&net.FlagLoopback != 0 || i.Flags&net.FlagMulticast == 0 {
			continue
		}
		addresses, _ := i.Addrs()
		for _, a := range addresses {
			if n, ok := a.(*net.IPNet); ok && n.IP.To4() != nil {
				list = append(list, [4]byte(n.IP.To4()))
			}
		}
	}
	return list
}

// A server's announcement: the service, where it is (port and host), its id and name, and the
// host's address.
func response(name string, ip net.IP, port uint16) []byte {
	instance := name + "." + service
	p := []byte{0, 0, 0x84, 0, 0, 0, 0, 4, 0, 0, 0, 0}
	p = record(p, service, 12, 1, 4500, labels(instance))
	where := []byte{0, 0, 0, 0, byte(port >> 8), byte(port)}
	p = record(p, instance, 33, 0x8001, 120, append(where, labels(host)...))
	p = record(p, instance, 16, 0x8001, 4500, text("id=standin", "name="+name))
	p = record(p, host, 1, 0x8001, 120, ip)
	return p
}

func record(p []byte, name string, kind, class uint16, ttl uint32, data []byte) []byte {
	p = append(p, labels(name)...)
	p = binary.BigEndian.AppendUint16(p, kind)
	p = binary.BigEndian.AppendUint16(p, class)
	p = binary.BigEndian.AppendUint32(p, ttl)
	p = binary.BigEndian.AppendUint16(p, uint16(len(data)))
	return append(p, data...)
}

func labels(name string) []byte {
	var b []byte
	for _, label := range strings.Split(strings.TrimSuffix(name, "."), ".") {
		b = append(b, byte(len(label)))
		b = append(b, label...)
	}
	return append(b, 0)
}

func text(entries ...string) []byte {
	var b []byte
	for _, e := range entries {
		b = append(b, byte(len(e)))
		b = append(b, e...)
	}
	return b
}

func must(err error) {
	if err != nil {
		log.Fatal(err)
	}
}
