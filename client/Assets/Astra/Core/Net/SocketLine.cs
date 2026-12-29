using System;
using System.Collections.Generic;
using System.IO;
using System.Net.WebSockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace Astra.Net
{
    /// <summary>
    /// The line as a WebSocket. Lines.java on the server is the other end and describes the messages. Everything here may happen on any thread: whoever uses it only
    /// waits for answers and asks for the rings that have come.
    /// </summary>
    public sealed class SocketLine : ILine
    {
        private const string Path = "/v1/line";
        private const byte Actions = 1, Orders = 2;
        private const int OpenMs = 10_000, AnswerMs = 5_000, CloseMs = 1_000;
        /// <summary>The server takes no longer message, packed.</summary>
        private const int Longest = 32 * 1024;

        private readonly Uri address;
        private volatile One one;

        /// <param name="server">Of the server as for HTTP: http becomes ws, https becomes wss.</param>
        public SocketLine(string server)
        {
            UriBuilder to = new(server.TrimEnd('/') + Path);
            to.Scheme = to.Scheme == "https" ? "wss" : "ws"; // the port stays what it was
            address = to.Uri;
        }

        public bool IsOpen => one is { open: true };

        public async Task<bool> Open(string token)
        {
            Close();
            One next = new(address);
            one = next;
            bool open = await next.Open(token).ConfigureAwait(false);
            if (open && one == next) return true;
            next.Close();
            return false;
        }

        public Task<HttpReply?> Ask(string path, string body, string mark)
        {
            byte[] text = Wire.Pack(body);
            byte[] head;
            if (path == "/v1/actions")
            {
                head = new byte[3 + mark.Length];
                head[1] = Actions;
                head[2] = (byte)mark.Length;
                Encoding.ASCII.GetBytes(mark, 0, mark.Length, head, 3);
            }
            else if (Battle(path) is long battle)
            {
                head = new byte[10];
                head[1] = Orders;
                for (int i = 0; i < 8; i++) head[2 + i] = (byte)(battle >> 56 - 8 * i);
            }
            else return Nothing;
            One on = one;
            return on is { open: true } && text.Length <= Longest ? on.Ask(head, text) : Nothing;
        }

        private static readonly Task<HttpReply?> Nothing = Task.FromResult<HttpReply?>(null);

        /// <summary>The number in /v1/battles/number/orders, null for any other path.</summary>
        private static long? Battle(string path)
        {
            string[] parts = path.Split('/');
            return parts.Length == 5 && parts[2] == "battles" && parts[4] == "orders" && long.TryParse(parts[3], out long battle) ? battle : (long?)null;
        }

        public Rings Rang() => one?.Rang() ?? Rings.None;

        public void Close()
        {
            One last = one;
            one = null;
            last?.Close();
        }

        /// <summary>One connection, from its beginning to its end. Once it is closed it stays so.</summary>
        private sealed class One
        {
            private readonly Uri address;
            private readonly ClientWebSocket socket = new();
            private readonly CancellationTokenSource end = new();
            private readonly SemaphoreSlim turn = new(1); // a socket sends one message after the other
            private readonly Dictionary<byte, TaskCompletionSource<HttpReply?>> waiting = new();
            private byte number;
            private Rings rings;
            private bool closed;
            public volatile bool open;

            public One(Uri address) => this.address = address;

            public async Task<bool> Open(string token)
            {
                try
                {
                    socket.Options.SetRequestHeader("Authorization", "Bearer " + token);
                    socket.Options.KeepAliveInterval = Timeout.InfiniteTimeSpan; // what the game asks anyway keeps it alive
                    if (!await InTime(socket.ConnectAsync(address, end.Token), OpenMs).ConfigureAwait(false)) return false;
                    lock (waiting) open = !closed;
                    if (open) _ = Task.Run(Listen);
                    return open;
                }
                catch (Exception) // no network, a server without lines, a proxy that lets none through: HTTP it is
                {
                    return false;
                }
            }

            /// <summary>
            /// False if it takes too long. Unity's own runtime needs that, and .NET, which runs the tests, does not: without a network, or if the server says nothing, its ConnectAsync
            /// neither ends nor listens to its token, and the app would never have a line again.
            /// </summary>
            private static async Task<bool> InTime(Task what, int ms)
            {
                using CancellationTokenSource early = new();
                if (await Task.WhenAny(what, Task.Delay(ms, early.Token)).ConfigureAwait(false) != what)
                {
                    _ = what.ContinueWith(t => _ = t.Exception, TaskScheduler.Default); // nobody waits for it any more
                    return false;
                }
                early.Cancel();
                await what.ConfigureAwait(false);
                return true;
            }

            public async Task<HttpReply?> Ask(byte[] head, byte[] text)
            {
                TaskCompletionSource<HttpReply?> answer = new(TaskCreationOptions.RunContinuationsAsynchronously);
                byte mine;
                lock (waiting)
                {
                    if (closed) return null;
                    do number = (byte)(number % 255 + 1);
                    while (waiting.ContainsKey(number));
                    waiting[mine = number] = answer;
                }
                head[0] = mine;
                byte[] all = new byte[head.Length + text.Length];
                Buffer.BlockCopy(head, 0, all, 0, head.Length);
                Buffer.BlockCopy(text, 0, all, head.Length, text.Length);
                Task<HttpReply?> sent = Send(all, answer.Task);
                using CancellationTokenSource early = new();
                Task late = Task.Delay(AnswerMs, early.Token);
                if (await Task.WhenAny(sent, late).ConfigureAwait(false) == late && !sent.IsCompleted)
                {
                    lock (waiting) waiting.Remove(mine);
                    Close(); // it still looks open, but nothing comes through any more
                    return new HttpReply(0, "");
                }
                early.Cancel();
                return await sent.ConfigureAwait(false);
            }

            private async Task<HttpReply?> Send(byte[] all, Task<HttpReply?> answer)
            {
                try
                {
                    await turn.WaitAsync(end.Token).ConfigureAwait(false);
                    try
                    {
                        await socket.SendAsync(new ArraySegment<byte>(all), WebSocketMessageType.Binary, true, end.Token).ConfigureAwait(false);
                    }
                    finally
                    {
                        turn.Release();
                    }
                }
                catch (Exception)
                {
                    Close();
                    return null;
                }
                return await answer.ConfigureAwait(false);
            }

            private async Task Listen()
            {
                byte[] room = new byte[4096];
                using MemoryStream message = new();
                try
                {
                    while (true)
                    {
                        WebSocketReceiveResult part = await socket.ReceiveAsync(new ArraySegment<byte>(room), end.Token).ConfigureAwait(false);
                        if (part.MessageType != WebSocketMessageType.Binary) break;
                        message.Write(room, 0, part.Count);
                        if (!part.EndOfMessage) continue;
                        Heard(message.ToArray());
                        message.SetLength(0);
                    }
                }
                catch (Exception) { } // cut off, or damaged: either way there is nothing more to hear
                Close();
            }

            private void Heard(byte[] all)
            {
                if (all.Length == 2 && all[0] == 0)
                {
                    lock (waiting) rings |= (Rings)all[1];
                    return;
                }
                byte[] text = new byte[all.Length - 3];
                Buffer.BlockCopy(all, 3, text, 0, text.Length);
                HttpReply reply = new(all[1] << 8 | all[2], Wire.Read(text));
                TaskCompletionSource<HttpReply?> who;
                lock (waiting)
                {
                    if (!waiting.TryGetValue(all[0], out who)) return;
                    waiting.Remove(all[0]);
                }
                who.TrySetResult(reply);
            }

            public Rings Rang()
            {
                lock (waiting)
                {
                    Rings all = rings;
                    rings = Rings.None;
                    return all;
                }
            }

            /// <summary>Whoever still waits for an answer has to ask in another way.</summary>
            public void Close()
            {
                List<TaskCompletionSource<HttpReply?>> left;
                lock (waiting)
                {
                    if (closed) return;
                    closed = true;
                    open = false;
                    left = new(waiting.Values);
                    waiting.Clear();
                }
                foreach (TaskCompletionSource<HttpReply?> who in left) who.TrySetResult(null);
                _ = HangUp();
            }

            private async Task HangUp()
            {
                try
                {
                    if (socket.State == WebSocketState.Open && await turn.WaitAsync(CloseMs).ConfigureAwait(false))
                    {
                        await InTime(socket.CloseOutputAsync(WebSocketCloseStatus.NormalClosure, null, end.Token), CloseMs).ConfigureAwait(false);
                    }
                }
                catch (Exception) { } // then the server finds out by itself
                try
                {
                    end.Cancel();
                    socket.Dispose();
                }
                catch (Exception) { }
            }
        }
    }
}
