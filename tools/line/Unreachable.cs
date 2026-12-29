using System;
using System.Collections.Generic;
using System.Net;
using System.Net.Sockets;
using System.Threading.Tasks;
using Astra.Net;

/// <summary>Whether the line gives up in time, in Unity's own runtime: without a network, with a server that says nothing, and with none. And whether it can be tried again.</summary>
internal static class Unreachable
{
    private static async Task<bool> GivesUp(SocketLine line)
    {
        Task<bool> open = line.Open("x");
        return await Task.WhenAny(open, Task.Delay(13_000)) == open && !open.Result;
    }

    private static async Task<bool> Try(string name, string server)
    {
        SocketLine line = new(server);
        bool good = await GivesUp(line) && await GivesUp(line);
        Console.WriteLine((good ? "ok      " : "FAILED  ") + name);
        return good;
    }

    private static int Main()
    {
        TcpListener silent = new(IPAddress.Loopback, 7001);
        silent.Start(); // connections wait there for ever
        bool[] all = Task.WhenAll(Try("no network", "http://10.0.2.2:8090"), Try("a silent server", "http://127.0.0.1:7001"), Try("no server", "http://127.0.0.1:7002")).Result;
        return Array.TrueForAll(all, good => good) ? 0 : 1;
    }
}
