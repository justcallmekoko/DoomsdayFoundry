package ashfallfx;

// Reconstruct categorical boundaries before splitting the image into textures.
// Vote for existing map colors so coastlines never acquire a muddy blended rim.
final class MapContours {
    private static final int[][] WEIGHTS={{7,9,0},{3,12,1},{1,12,3},{0,9,7}};
    static byte[] expand(byte[] input,int width,int height){
        byte[] output=new byte[input.length*16];
        int[] votes=new int[256],neighbors=new int[9];
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            for(int j=0;j<3;j++)for(int i=0;i<3;i++){
                int pos=Math.clamp(y+j-1,0,height-1)*width+Math.clamp(x+i-1,0,width-1);
                neighbors[j*3+i]=input[pos]&255;
            }
            for(int v=0;v<4;v++)for(int u=0;u<4;u++){
                int best=neighbors[4];
                for(int j=0;j<3;j++)for(int i=0;i<3;i++)
                    votes[neighbors[j*3+i]]+=WEIGHTS[v][j]*WEIGHTS[u][i];
                for(int color:neighbors)if(votes[color]>votes[best])best=color;
                for(int color:neighbors)votes[color]=0;
                output[(y*4+v)*width*4+x*4+u]=(byte)best;
            }
        }
        return output;
    }
}
