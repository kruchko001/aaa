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

    /// <summary>Where something has happened that the player did not do. The server has the same numbers.</summary>
    [System.Flags]
    public enum Rings
    {
        None = 0,
        Town = 1,
        Board = 2,
        War = 4,
    }

    /// <summary>
    /// A line that stays open beside HTTP. What the game sends all the time goes over it without the headers of a request, and the server can ring. Nothing depends on it:
    /// whatever it cannot carry goes over HTTP.
    /// </summary>
    public interface ILine
    {
        bool IsOpen { get; }

        /// <summary>False, not an exception, if there is none to be had. One that is open already is given up.</summary>
        Task<bool> Open(string token);

        /// <summary>
        /// Asks as a POST over HTTP would. Null if this cannot go over the line, or if it was cut off: then the request may or may not have arrived, and goes over HTTP.
        /// Status 0 if no answer came in time; then the line is closed.
        /// </summary>
        Task<HttpReply?> Ask(string path, string body, string mark);

        /// <summary>What has rung since the last time.</summary>
        Rings Rang();

        void Close();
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
