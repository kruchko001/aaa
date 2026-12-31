using System;
using System.Globalization;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using Astra.Rules;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;

namespace Astra.Net
{
    /// <summary>Makes the new document out of the old one and what has changed. Change.java makes the changes and describes their form; golden/changes.json holds both to the same.</summary>
    public static class Change
    {
        /// <summary>The old document itself is changed, and is of no use afterwards: only what is returned counts.</summary>
        public static JToken Into(JToken old, JObject change)
        {
            if (change.TryGetValue("=", out JToken value)) return value;
            JToken gone = change["-"];
            JObject other = (JObject)change["~"], put = (JObject)change["+"];
            if (old is JObject o)
            {
                if (gone != null)
                    foreach (JToken name in gone)
                        if (!o.Remove((string)name)) throw new FormatException("nothing to remove: " + name);
                if (other != null)
                    foreach (JProperty p in other.Properties())
                        Replace(o[p.Name], (JObject)p.Value, now => o[p.Name] = now);
                return o;
            }
            JArray a = (JArray)old;
            if (gone != null)
                foreach (int at in gone.Select(g => (int)g).Reverse()) a.RemoveAt(at);
            if (put != null)
                foreach (JProperty p in put.Properties()) a.Insert(Place(p), p.Value);
            if (other != null)
                foreach (JProperty p in other.Properties())
                    Replace(a[Place(p)], (JObject)p.Value, now => a[Place(p)] = now);
            return a;
        }

        private static void Replace(JToken old, JObject change, Action<JToken> set)
        {
            JToken now = Into(old, change);
            if (!ReferenceEquals(now, old)) set(now);
        }

        private static int Place(JProperty p) => int.Parse(p.Name, CultureInfo.InvariantCulture);
    }

    /// <summary>
    /// Reads a town as the server sends it to a device that has named the mark of the one it has: the whole town, only what has changed since, or, without a mark,
    /// nothing but the time. What does not fit together is no answer.
    /// </summary>
    public sealed class TownReader : JsonConverter<Town>
    {
        private readonly Town had;

        public TownReader(Town had) => this.had = had;

        public override bool CanWrite => false;

        public override void WriteJson(JsonWriter writer, Town value, JsonSerializer serializer) => throw new NotSupportedException();

        public override Town ReadJson(JsonReader reader, Type type, Town existing, bool hasExisting, JsonSerializer serializer)
        {
            if (reader.TokenType == JsonToken.Null) return null;
            JObject sent = JObject.Load(reader);
            if (sent["serverTime"] is not JValue { Type: JTokenType.Integer }) throw new JsonSerializationException("not from our server");
            Town head = new() { serverTime = (long)Taken(sent, "serverTime"), revision = (long)Taken(sent, "revision"), mark = (string)Taken(sent, "mark") };
            JObject change = (JObject)Taken(sent, "change");
            string sum = (string)Taken(sent, "sum");
            JObject all = sent;
            if (!sent.HasValues) // not the whole town
            {
                if (had?.all == null || change == null && (head.mark ??= had.mark) != had.mark) throw new JsonSerializationException("a change of a town that is not here");
                all = change == null ? had.all : Changed(change);
            }
            Town town = all.ToObject<Town>();
            (town.serverTime, town.revision, town.mark, town.all) = (head.serverTime, head.revision, head.mark, all);
            if (change != null && Sum(town.village) != sum) throw new JsonSerializationException("not the town of the server");
            return town;
        }

        private JObject Changed(JObject change)
        {
            try
            {
                return (JObject)Change.Into(had.all.DeepClone(), change);
            }
            catch (Exception e) when (e is not JsonException)
            {
                throw new JsonSerializationException("a change that does not fit", e);
            }
        }

        private static JToken Taken(JObject from, string name)
        {
            JToken value = from[name];
            from.Remove(name);
            return value;
        }

        /// <summary>The same as on the server, if the town is the same.</summary>
        public static string Sum(Village v) => Sum(v.Digest());

        public static string Sum(string text)
        {
            using SHA256 sha = SHA256.Create();
            return Convert.ToBase64String(sha.ComputeHash(Encoding.UTF8.GetBytes(text)), 0, 8).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        }
    }
}
