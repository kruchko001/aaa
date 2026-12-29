using System.Collections.Generic;
using System.Threading.Tasks;

namespace Astra.Net
{
    public readonly struct HttpReply
    {
        /// <summary>0 when no reply came: the request may or may not have arrived.</summary>
        public readonly int status;
        public readonly string body;

        public HttpReply(int status, string body)
        {
            this.status = status;
            this.body = body;
        }
    }

    /// <summary>Sends one request. Must come back with status 0, not throw, when the network fails.</summary>
    public interface ITransport
    {
        Task<HttpReply> Send(string method, string path, string body, IReadOnlyDictionary<string, string> headers);
    }

    /// <summary>Texts kept on the device: identity, unsent actions, and copies of what the server has sent, so that it need not send it again. What counts is always the server's.</summary>
    public interface IStore
    {
        string Read(string key);
        void Write(string key, string value);
        void Delete(string key);
    }

    /// <summary>Time since some moment, never set back. The device's own calendar clock is not used anywhere.</summary>
    public interface ISteadyClock
    {
        long Milliseconds { get; }
    }
}
